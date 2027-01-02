package com.henriquesebastiao.downtify.core.player

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.session.MediaController
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.henriquesebastiao.downtify.core.data.di.ApplicationScope
import com.henriquesebastiao.downtify.core.data.library.LibraryRepository
import com.henriquesebastiao.downtify.core.data.library.RecentsRepository
import com.henriquesebastiao.downtify.core.data.listens.accountOwner
import com.henriquesebastiao.downtify.core.data.playback.playbackOwner
import com.henriquesebastiao.downtify.core.model.PlaybackContext
import com.henriquesebastiao.downtify.core.model.PodcastEpisode
import com.henriquesebastiao.downtify.core.model.PodcastShow
import com.henriquesebastiao.downtify.core.model.RemoteSong
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.core.network.session.SessionStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The UI's handle on playback: a [MediaController] connected to
 * [PlaybackService], exposed as a [StateFlow]. The activity [connect]s it on
 * start and [release]s it on stop, so the service can stop once paused.
 */
// One small function per thing the UI can ask of playback: the count follows the feature list.
@Suppress("TooManyFunctions")
@OptIn(UnstableApi::class)
@Singleton
class PlayerController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val library: LibraryRepository,
    private val recents: RecentsRepository,
    private val sessions: SessionStore,
    private val resolver: StreamResolver,
    private val readAhead: ReadAheadBuffer,
    @ApplicationScope scope: CoroutineScope,
) {
    private val main = CoroutineScope(scope.coroutineContext + Dispatchers.Main.immediate)
    private val mutex = Mutex()
    private var controller: MediaController? = null
    private var ticker: Job? = null
    private val mutableState = MutableStateFlow(PlayerState())
    private val mutableEvents = MutableSharedFlow<PlayerEvent>(extraBufferCapacity = 1)

    /** Everything, position ticks included (twice a second while playing): collect it only where shown. */
    val state: StateFlow<PlayerState> = mutableState.asStateFlow()

    /** Whether anything is loaded, for the shell (which must not recompose on every tick). */
    val hasMedia: StateFlow<Boolean> = mutableState
        .map { it.hasMedia }
        .distinctUntilChanged()
        .stateIn(scope, SharingStarted.Eagerly, false)

    /** Snackbar-worthy moments, such as a song added to the queue. */
    val events: SharedFlow<PlayerEvent> = mutableEvents.asSharedFlow()

    /** The playing track and context, without position ticks. */
    val nowPlaying: StateFlow<NowPlayingRef> = mutableState
        .map {
            NowPlayingRef(
                it.track?.id,
                it.episode?.episodeId,
                it.stream?.videoId,
                it.isPlaying,
                it.context,
                it.mode,
            )
        }
        .distinctUntilChanged()
        .stateIn(scope, SharingStarted.Eagerly, NowPlayingRef())

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            refresh(queueChanged = QUEUE_EVENTS.any(events::contains))
        }

        override fun onPlayerError(error: PlaybackException) {
            mutableState.update { it.copy(error = classify(error)) }
        }
    }

    init {
        main.launch {
            readAhead.state.collect { status ->
                mutableState.update { it.copy(readAheadReady = status.ready, readAheadTarget = status.target) }
            }
        }
        // Library changes (a sync) can fill in details of the playing track.
        main.launch { library.library.collect { refresh() } }
    }

    suspend fun connect(): MediaController = mutex.withLock {
        controller?.takeIf { it.isConnected }?.let { return it }
        controller?.removeListener(listener)
        controller?.release()
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val built = withContext(Dispatchers.Main) { MediaController.Builder(context, token).buildAsync().await() }
        built.addListener(listener)
        controller = built
        refresh(queueChanged = true)
        built
    }

    private var releasePending = false
    // Guests send selections to the host. Mutating their follower queue locally
    // would cause followRoom to interpret a tap as leaving the room.
    private var guestRequest: ((track: Track, playNow: Boolean) -> Unit)? = null

    fun enterRoom(request: ((Track, Boolean) -> Unit)?) {
        guestRequest = request
        inRoom = true
    }

    fun roomNotice(message: String) {
        mutableEvents.tryEmit(PlayerEvent.RoomNotice(message))
    }

    var inRoom = false
        set(value) {
            field = value
            if (!value) guestRequest = null
            if (!value && releasePending) release()
        }

    suspend fun connectActivity() {
        releasePending = false
        connect()
    }

    /** Local pause (including a sleep timer) or a new selection takes precedence over sync. */
    suspend fun followRoom(track: Track, position: Long, playing: Boolean, lastId: String, wasPlaying: Boolean): Boolean {
        val remote = connect()
        if (lastId.isNotEmpty()) {
            if (remote.currentMediaItem?.mediaId != lastId) return false
            if (wasPlaying && !remote.playWhenReady && remote.playbackState != Player.STATE_ENDED) return false
        }
        if (lastId != track.id) {
            remote.pause()
            remote.repeatMode = Player.REPEAT_MODE_OFF
            remote.setPlaybackSpeed(1f)
            remote.setMediaItem(MediaItems.from(track, sessions.current?.baseUrl), position)
            remote.playlistMetadata = MediaMetadata.EMPTY
            remote.prepare()
        } else if (kotlin.math.abs(remote.currentPosition - position) > 1200L) {
            remote.seekTo(position)
        }
        remote.playWhenReady = playing
        return true
    }

    fun release() {
        releasePending = true
        if (inRoom) return
        main.launch {
            mutex.withLock {
                if (inRoom || !releasePending) return@withLock
                ticker?.cancel()
                controller?.removeListener(listener)
                controller?.release()
                controller = null
            }
        }
    }

    /** Keep the existing blank resume shortcut. Android can also send a partial search. */
    suspend fun playLibrarySearch(query: String) {
        if (query.isNotBlank()) {
            playbackCommand(spokenCommand, query, androidSearch = true)
            return
        }
        val owner = withContext(Dispatchers.IO) {
            sessions.ensureLoaded()
            sessions.current?.playbackOwner
        } ?: return
        val player = connect()
        if (sessions.current?.playbackOwner != owner) return
        player.sendCustomCommand(resumeCommand, Bundle().apply { putString("owner", owner) }).await()
    }

    suspend fun resumeOrSwitchPlaylist(): Boolean = playbackCommand(smartCommand)

    /** An explicit request can arrive without an activity to release a controller. */
    private suspend fun playbackCommand(
        command: SessionCommand,
        text: String? = null,
        androidSearch: Boolean = false,
    ): Boolean = withContext(Dispatchers.Main.immediate) {
        if (text != null && (text.isBlank() || text.length > MAX_MUSIC_REQUEST)) return@withContext false
        // Meta can launch a completely cold process before the first activity bind.
        if (inRoom) return@withContext false
        val paired = withContext(Dispatchers.IO) {
            sessions.ensureLoaded()
            sessions.current
        } ?: return@withContext false
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        try {
            val remote = future.await()
            if (sessions.current?.token != paired.token || inRoom) return@withContext false
            val args = Bundle().apply {
                putString("owner", paired.playbackOwner)
                putString("account", paired.accountOwner)
                if (text != null) {
                    putString("query", text)
                    putBoolean("androidSearch", androidSearch)
                }
            }
            remote.sendCustomCommand(command, args).await().resultCode == SessionResult.RESULT_SUCCESS
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        } finally {
            MediaController.releaseFuture(future)
        }
    }

    /** A null index starts at the head of the active play order. A row tap always plays that song. */
    fun play(tracks: List<Track>, startIndex: Int?, from: PlaybackContext) {
        if (tracks.isEmpty()) return
        val session = sessions.current ?: return
        if (inRoom) {
            val selected = tracks[startIndex?.coerceIn(tracks.indices) ?: 0]
            guestRequest?.let { it(selected, true); return }
            main.launch {
                if (playFromRoom(selected)) recents.record(session, from, selected.id.takeIf { selected.hasCover })
            }
            return
        }
        main.launch {
            val player = connect()
            if (sessions.current?.token != session.token) return@launch
            val baseUrl = session.baseUrl
            val items = tracks.map { MediaItems.from(it, baseUrl) }
            val start = startIndex?.coerceIn(tracks.indices)
            player.setMusicQueue(items, start)
            player.setPlaybackSpeed(1f)
            player.playlistMetadata = MediaItems.contextMetadata(from)
            player.prepare()
            player.play()
            mutableState.update { it.copy(error = null) }
            recents.record(session, from, tracks[start ?: 0].takeIf { it.hasCover }?.id ?: tracks.firstOrNull { it.hasCover }?.id)
        }
    }

    /**
     * Plays songs that aren't in the library, in full, from the server's
     * stream cache — the queue works through downloaded and streamed rows
     * alike. Streaming rows never reach [recents]: there is no library id
     * to remember them by.
     */
    fun playStreams(entries: List<StreamEntry>, startIndex: Int, from: PlaybackContext) {
        if (entries.isEmpty()) return
        if (inRoom) {
            playCatalogInRoom(entries[startIndex.coerceIn(entries.indices)].song, from)
            return
        }
        main.launch {
            val player = connect()
            val start = startIndex.coerceIn(entries.indices)
            player.setMusicQueue(entries.map { MediaItems.stream(it.song, it.videoId) }, start)
            player.setPlaybackSpeed(1f)
            player.playlistMetadata = MediaItems.contextMetadata(from)
            player.prepare()
            player.play()
            mutableState.update { it.copy(error = null) }
        }
    }

    /**
     * Appends streamed songs behind the current one: the rows after a tap
     * resolve in the background while the tapped song already plays.
     */
    fun appendStreams(entries: List<StreamEntry>) {
        if (entries.isEmpty() || inRoom) return
        main.launch {
            val player = connect()
            val baseUrl = sessions.current?.baseUrl ?: return@launch
            player.addMediaItems(entries.map { MediaItems.stream(it.song, it.videoId) })
        }
    }

    /** Plays a downloaded episode from where the server says the user stopped. */
    fun playEpisode(episode: PodcastEpisode, show: PodcastShow) {
        val baseUrl = sessions.current?.baseUrl ?: return
        val item = MediaItems.episode(episode, show, baseUrl) ?: return
        main.launch {
            val player = connect()
            player.setMediaItem(item, (episode.resumeAtSeconds ?: 0) * MS_PER_SECOND)
            player.shuffleModeEnabled = false
            player.repeatMode = Player.REPEAT_MODE_OFF
            player.playlistMetadata = MediaMetadata.EMPTY
            player.prepare()
            player.play()
            mutableState.update { it.copy(error = null) }
        }
    }

    /** 10 seconds back, for an episode. */
    fun skipBack() = command { it.seekBack() }

    /** 30 seconds forward, for an episode. */
    fun skipForward() = command { it.seekForward() }

    fun setSpeed(speed: Float) = command { it.setPlaybackSpeed(speed) }

    fun togglePlayPause() = command {
        if (it.isPlaying) {
            it.pause()
        } else {
            if (it.playbackState == Player.STATE_IDLE) it.prepare()
            if (it.playbackState == Player.STATE_ENDED) it.seekToDefaultPosition()
            it.play()
        }
    }

    fun pause() = command { it.pause() }

    fun resume() = command {
        if (it.playbackState == Player.STATE_IDLE) it.prepare()
        it.play()
    }

    fun next() = command { it.seekToNext() }

    fun previousTrack() = command { it.seekToPreviousMediaItem() }
    fun previous() = command { it.seekToPrevious() }

    fun seekTo(positionMs: Long) = command {
        it.seekTo(positionMs)
        mutableState.update { s -> s.copy(positionMs = positionMs, sampledAtMs = SystemClock.elapsedRealtime()) }
    }

    fun skipTo(index: Int) = command { it.seekToDefaultPosition(index) }

    /** "Add to queue": plays after the current song and anything queued before it. */
    private suspend fun enqueue(track: Track): SessionResult {
        val args = Bundle().apply { putString(PlaybackService.EXTRA_TRACK_ID, track.id) }
        val command = SessionCommand(PlaybackService.ACTION_ADD_TO_QUEUE, Bundle.EMPTY)
        return connect().sendCustomCommand(command, args).await()
    }

    internal fun playCatalogInRoom(song: RemoteSong, from: PlaybackContext) {
        val saved = library.library.value?.findSong(song)
        if (saved != null) play(listOf(saved), 0, from)
        else roomNotice("Add this song to the server library to play it in the room.")
    }

    /** Keep the previous song in history and the shared queue intact. */
    suspend fun playFromRoom(track: Track): Boolean {
        val session = sessions.current ?: return false
        val player = connect()
        if (!inRoom || guestRequest != null || sessions.current?.token != session.token) return false
        val item = MediaItems.from(track, session.baseUrl)
        if (player.mediaItemCount == 0 || state.value.track == null) {
            player.setMediaItem(item)
        } else if (player.currentMediaItem?.mediaId == track.id) {
            player.seekTo(0)
        } else {
            val index = player.currentMediaItemIndex + 1
            val existing = state.value.upNext.firstOrNull { it.trackId == track.id }?.index
            if (existing != null && existing >= index && existing < player.mediaItemCount &&
                player.getMediaItemAt(existing).mediaId == track.id) {
                if (existing != index) player.moveMediaItem(existing, index)
            } else {
                player.addMediaItem(index, item)
            }
            player.seekToDefaultPosition(index)
        }
        player.setPlaybackSpeed(1f)
        player.prepare()
        player.play()
        refresh(queueChanged = true)
        mutableState.update { it.copy(error = null) }
        return true
    }

    suspend fun enqueueFromRoom(track: Track): Boolean =
        if (state.value.track == null) playFromRoom(track) else enqueue(track).resultCode == SessionResult.RESULT_SUCCESS

    fun addToQueue(track: Track) {
        guestRequest?.let { it(track, false); return }
        if (inRoom && state.value.track == null) {
            main.launch { playFromRoom(track) }
            return
        }
        main.launch {
            val result = enqueue(track)
            if (result.resultCode != SessionResult.RESULT_SUCCESS) return@launch
            val id = result.extras.getString(PlaybackService.EXTRA_QUEUE_ADD_ID) ?: return@launch
            mutableEvents.emit(PlayerEvent.AddedToQueue(id))
        }
    }

    fun undoQueueAdd(additionId: String) = command { controller ->
        val args = Bundle().apply { putString(PlaybackService.EXTRA_QUEUE_ADD_ID, additionId) }
        controller.sendCustomCommand(SessionCommand(PlaybackService.ACTION_UNDO_QUEUE_ADD, Bundle.EMPTY), args)
    }

    /**
     * Moves the item at [from] to play right after the item at [after] (indices in the
     * player's list); [queued] says whether it now belongs to "Next in queue".
     */
    fun moveInQueue(from: Int, after: Int, queued: Boolean) {
        main.launch {
            val args = Bundle().apply {
                putInt(PlaybackService.EXTRA_FROM, from)
                putInt(PlaybackService.EXTRA_AFTER, after)
                putBoolean(PlaybackService.EXTRA_QUEUED, queued)
            }
            connect().sendCustomCommand(SessionCommand(PlaybackService.ACTION_MOVE_IN_QUEUE, Bundle.EMPTY), args)
        }
    }

    /** Takes the item at [index] out of the queue. */
    fun removeFromQueue(index: Int) = command {
        if (index != it.currentMediaItemIndex && index in 0 until it.mediaItemCount) it.removeMediaItem(index)
    }

    /** Takes out every song the user queued that hasn't played yet. */
    fun clearQueued() = command { player ->
        state.value.upNext.filter { it.queued }.map { it.index }.sortedDescending().forEach(player::removeMediaItem)
    }

    fun cycleMode() = command { player ->
        advanceMode(player)
    }

    fun dismissError() = mutableState.update { it.copy(error = null) }

    private fun command(block: (MediaController) -> Unit) {
        main.launch { block(connect()) }
    }

    private data class CurrentContent(val track: Track?, val episode: PlayingEpisode?, val stream: PlayingStream?)

    private fun contentOf(item: MediaItem?): CurrentContent {
        val episode = item?.let(MediaItems::episodeOf)
        val stream = if (episode == null) item?.let(MediaItems::streamOf) else null
        val track = if (episode == null && stream == null) {
            item?.let { library.library.value?.byId?.get(it.mediaId) ?: MediaItems.trackFromMetadata(it) }
        } else {
            null
        }
        return CurrentContent(track, episode, stream)
    }

    private fun isNewContent(old: PlayerState, content: CurrentContent): Boolean = old.track?.id != content.track?.id ||
        old.episode?.episodeId != content.episode?.episodeId ||
        old.stream?.videoId != content.stream?.videoId

    private fun refresh(queueChanged: Boolean = false) {
        val player = controller ?: return
        val item = player.currentMediaItem
        val (track, episode, stream) = contentOf(item)
        // Walking the whole list is the costly part: only when the list, its order or the current item moved.
        val upNext = if (queueChanged) upNextOf(player) else mutableState.value.upNext
        mutableState.update { old ->
            old.copy(
                track = track,
                episode = episode,
                stream = stream,
                speed = player.playbackParameters.speed,
                isPlaying = player.isPlaying,
                isBuffering = player.playbackState == Player.STATE_BUFFERING,
                positionMs = player.currentPosition.coerceAtLeast(0),
                sampledAtMs = SystemClock.elapsedRealtime(),
                durationMs = player.duration.takeIf { it != C.TIME_UNSET }
                    ?: ((track?.duration ?: 0.0) * 1000).toLong().takeIf { it > 0 }
                    ?: item?.mediaMetadata?.durationMs
                    ?: 0L,
                shuffle = player.shuffleModeEnabled,
                repeat = when (player.repeatMode) {
                    Player.REPEAT_MODE_ALL -> RepeatMode.All
                    Player.REPEAT_MODE_ONE -> RepeatMode.One
                    else -> RepeatMode.Off
                },
                upNext = upNext,
                currentIndex = player.currentMediaItemIndex,
                context = MediaItems.contextOf(player.playlistMetadata),
                quality = item?.mediaId?.let(resolver::qualityOf),
                fromPhone = item?.mediaId?.let(resolver::isLocal) == true,
                error = if (isNewContent(old, CurrentContent(track, episode, stream))) null else old.error,
            )
        }
        if (player.isPlaying) startTicker() else ticker?.cancel()
    }

    private fun upNextOf(player: Player): List<QueueEntry> = PlayOrder.fromCurrent(player).drop(1).map { i ->
        val item = player.getMediaItemAt(i)
        QueueEntry(
            index = i,
            trackId = item.mediaId,
            title = item.mediaMetadata.title?.toString().orEmpty(),
            artist = item.mediaMetadata.artist?.toString().orEmpty(),
            queued = MediaItems.isQueued(item),
            artworkUrl = item.mediaMetadata.artworkUri?.toString(),
        )
    }

    private fun startTicker() {
        if (ticker?.isActive == true) return
        ticker = main.launch {
            while (isActive) {
                val player = controller ?: break
                mutableState.update {
                    it.copy(
                        positionMs = player.currentPosition.coerceAtLeast(0),
                        sampledAtMs = SystemClock.elapsedRealtime(),
                    )
                }
                delay(TICK_MS)
            }
        }
    }

    private fun classify(error: PlaybackException): PlaybackError {
        val cause = error.cause
        val isStream = controller?.currentMediaItem?.let(MediaItems::streamOf) != null
        return when {
            cause is HttpDataSource.InvalidResponseCodeException && cause.responseCode == 401 ->
                PlaybackError.Unauthorized

            cause is HttpDataSource.InvalidResponseCodeException && cause.responseCode == 404 && isStream ->
                PlaybackError.OldServer

            cause is HttpDataSource.InvalidResponseCodeException && cause.responseCode == 404 ->
                PlaybackError.NotFound

            error.errorCode in NETWORK_ERRORS -> PlaybackError.Network

            else -> PlaybackError.Other
        }
    }

    private companion object {
        const val MS_PER_SECOND = 1000L
        const val TICK_MS = 500L
        val QUEUE_EVENTS = intArrayOf(
            Player.EVENT_TIMELINE_CHANGED,
            Player.EVENT_MEDIA_ITEM_TRANSITION,
            Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
        )
        val NETWORK_ERRORS = setOf(
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
        )
    }
}

/** One not-downloaded row with the video the server streams for it. */
data class StreamEntry(val song: RemoteSong, val videoId: String)

/** Let Media3 start at the head of the shuffled order unless the listener picked a song. */
internal fun Player.setMusicQueue(items: List<MediaItem>, index: Int? = null) {
    if (index == null) setMediaItems(items, true) else setMediaItems(items, index, C.TIME_UNSET)
}

/** Never leave shuffle and repeat active together, including after a remote mode change. */
internal fun advanceMode(player: Player) {
    val repeat = player.repeatMode != Player.REPEAT_MODE_OFF
    val shuffle = player.shuffleModeEnabled
    player.repeatMode = Player.REPEAT_MODE_OFF
    player.shuffleModeEnabled = !repeat && !shuffle
    if (!repeat && shuffle) player.repeatMode = Player.REPEAT_MODE_ONE
}
