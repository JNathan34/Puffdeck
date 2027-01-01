package com.henriquesebastiao.downtify.core.player

import androidx.media3.common.Player
import com.henriquesebastiao.downtify.core.data.library.LibraryRepository
import com.henriquesebastiao.downtify.core.data.library.LibrarySnapshot
import com.henriquesebastiao.downtify.core.data.library.RecentsRepository
import com.henriquesebastiao.downtify.core.model.PlaybackContext
import com.henriquesebastiao.downtify.core.model.PlaybackContextType
import com.henriquesebastiao.downtify.core.model.Playlist
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.core.network.session.Session
import com.henriquesebastiao.downtify.core.network.session.SessionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal data class MusicPlaylist(val context: PlaybackContext, val tracks: List<Track>)

/** Derive the position from the queue itself so that a restored or manually chosen playlist works too. */
internal fun nextMusicPlaylist(
    snapshot: LibrarySnapshot,
    playlists: List<Playlist>,
    current: PlaybackContext?,
): MusicPlaylist? {
    val ordered = playlists.filterNot { it.liked || it.name.isBlank() || it.trackIds.isEmpty() }
        .sortedWith(compareByDescending<Playlist> { it.favorite }.thenBy { it.title.lowercase() }.thenBy { it.name })
    val currentId = current?.takeIf { it.type == PlaybackContextType.Playlist }?.refId
    val start = ordered.indexOfFirst { it.name == currentId } + 1
    for (offset in ordered.indices) {
        val list = ordered[(start + offset) % ordered.size]
        if (list.name == currentId || list.title.substringBeforeLast(".m3u").trim().lowercase() in
            setOf("audiobook", "audiobooks")) continue
        val songs = snapshot.tracks(list.trackIds).filterNot { it.file.endsWith(".m4b", ignoreCase = true) }
        if (songs.isNotEmpty()) {
            return MusicPlaylist(PlaybackContext(PlaybackContextType.Playlist, list.name, list.title), songs)
        }
    }
    return null
}

/** The existing playback service owns this action, including rapid consecutive button presses. */
internal class PlaylistSwitcher(
    private val library: LibraryRepository,
    private val recents: RecentsRepository,
    private val sessions: SessionStore,
) {
    private val commands = Mutex()

    suspend fun playNamed(
        player: Player,
        paired: Session,
        catalog: CarLibrary,
        text: String,
        androidSearch: Boolean,
        active: () -> Boolean,
    ): Boolean = commands.withLock {
        fun allowed() = active() && sessions.current?.token == paired.token &&
            catalog.snapshot === library.library.value && catalog.playlists == library.playlists.value &&
            catalog.likedIds == library.likedIds.value
        if (!allowed()) return@withLock false
        replaceQueue(player, paired, ::allowed) {
            catalog.spokenMusic(text, androidSearch)
        }
    }

    suspend fun run(player: Player, paired: Session, active: () -> Boolean): Boolean = commands.withLock {
        fun allowed() = sessions.current?.token == paired.token && active()
        if (!allowed()) return@withLock false
        // BUFFERING with playWhenReady counts as started, even when the next press is immediate.
        if (player.mediaItemCount > 0 && (!player.playWhenReady ||
                player.playbackState == Player.STATE_ENDED || player.playbackState == Player.STATE_IDLE)) {
            return@withLock resumeQueue(player)
        }

        replaceQueue(player, paired, ::allowed) { original ->
            // Room publishes tracks and playlists separately on a cold start.
            val (snapshot, lists) = withTimeoutOrNull(1_500L) {
                combine(library.library, library.playlists, ::Pair).first { it.first != null && it.second.isNotEmpty() }
            } ?: return@replaceQueue null
            nextMusicPlaylist(checkNotNull(snapshot), lists, original)
        }
    }

    private suspend fun replaceQueue(
        player: Player,
        paired: Session,
        allowed: () -> Boolean,
        select: suspend (PlaybackContext?) -> MusicPlaylist?,
    ): Boolean {
        val original = MediaItems.contextOf(player.playlistMetadata)
        val item = player.currentMediaItem?.mediaId
        val playing = player.playWhenReady
        val (next, items) = withContext(Dispatchers.Default) {
            val next = select(original) ?: return@withContext null
            next to next.tracks.map { MediaItems.from(it, paired.baseUrl) }
        } ?: return false
        // Never undo a pause, account change, lost route, or manual selection during the lookup.
        if (!allowed() || player.playWhenReady != playing || player.currentMediaItem?.mediaId != item ||
            MediaItems.contextOf(player.playlistMetadata) != original) return false
        player.setMusicQueue(items)
        player.setPlaybackSpeed(1f)
        player.playlistMetadata = MediaItems.contextMetadata(next.context)
        player.prepare()
        player.play()
        recents.record(paired, next.context, next.tracks.firstOrNull { it.hasCover }?.id)
        return true
    }
}
