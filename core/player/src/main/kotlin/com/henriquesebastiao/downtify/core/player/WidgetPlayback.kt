package com.henriquesebastiao.downtify.core.player

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.henriquesebastiao.downtify.core.data.playback.PlaybackRepository
import com.henriquesebastiao.downtify.core.model.Album
import com.henriquesebastiao.downtify.core.model.PlaybackContext
import com.henriquesebastiao.downtify.core.model.PlaybackContextType
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.withContext

internal val widgetCommand = SessionCommand("uk.plexpoint.puffdeck.WIDGET", Bundle.EMPTY)

enum class WidgetAction {
    TOGGLE, PREVIOUS, NEXT, MODE, LIKE, ALBUM;

    internal fun applyTo(player: Player) {
        when (this) {
            TOGGLE -> if (player.wantsPlayback()) {
                player.pause()
            } else {
                if (player.playbackState == Player.STATE_ENDED) player.seekToDefaultPosition()
                if (player.playbackState == Player.STATE_IDLE) player.prepare()
                player.play()
            }
            PREVIOUS -> if (player.hasPreviousMediaItem()) player.seekToPreviousMediaItem() else player.seekTo(0)
            NEXT -> if (player.hasNextMediaItem()) player.seekToNextMediaItem()
            MODE -> advanceMode(player)
            LIKE, ALBUM -> Unit // Handled by the library in PlaybackService.
        }
    }
}

private fun Player.wantsPlayback() = playWhenReady && playbackState != Player.STATE_ENDED && playbackState != Player.STATE_IDLE

data class WidgetTrack(
    val owner: String,
    val item: MediaItem?,
    val playing: Boolean,
    val shuffle: Boolean,
    val repeat: Int,
    val hasNext: Boolean,
)

/** Listen to the existing service. A widget on the launcher never keeps a controller bound. */
@Singleton
class WidgetPlayback @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: PlaybackRepository,
) : Player.Listener {
    private var player: Player? = null
    private var owner: String? = null
    private val current = MutableStateFlow<WidgetTrack?>(null)
    val live = current.asStateFlow()

    internal fun attach(player: Player, owner: String?) {
        detach()
        this.player = player
        this.owner = owner
        player.addListener(this)
        publish(player)
    }

    internal fun detach() {
        player?.removeListener(this)
        player = null
        owner = null
        current.value = null
    }

    override fun onEvents(player: Player, events: Player.Events) = publish(player)

    private fun publish(player: Player) {
        val key = owner ?: return
        current.value = WidgetTrack(
            key, player.currentMediaItem, player.wantsPlayback(),
            player.shuffleModeEnabled, player.repeatMode, player.hasNextMediaItem(),
        )
    }

    suspend fun saved(owner: String, baseUrl: String): WidgetTrack? {
        val snapshot = repository.load(owner) ?: return null
        val index = if (snapshot.shuffle) snapshot.shuffleOrder.indexOf(snapshot.index) else snapshot.index
        return WidgetTrack(
            owner, MediaItems.restored(snapshot.items[snapshot.index], baseUrl), false,
            snapshot.shuffle, snapshot.repeatMode, index < snapshot.items.lastIndex || snapshot.repeatMode == Player.REPEAT_MODE_ALL,
        )
    }

    /** An app-only session command waits for queue restoration even when the process was cold. */
    @androidx.annotation.OptIn(UnstableApi::class)
    suspend fun send(action: WidgetAction, track: String?, liked: Boolean, owner: String? = null) = withContext(Dispatchers.Main.immediate) {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        try {
            val controller = future.await()
            val args = Bundle().apply {
                putString("action", action.name)
                putString("track", track)
                putString("owner", owner)
                putBoolean("liked", liked)
            }
            controller.sendCustomCommand(widgetCommand, args).await()
            Unit
        } finally {
            MediaController.releaseFuture(future)
        }
    }
}

internal fun playWidgetAlbum(player: Player, album: Album, baseUrl: String) {
    // Reset position explicitly. With shuffle active, resetPosition=true can select a random first item.
    player.setMediaItems(album.tracks.map { MediaItems.from(it, baseUrl) }, 0, 0L)
    player.setPlaybackSpeed(1f)
    player.repeatMode = Player.REPEAT_MODE_OFF
    player.shuffleModeEnabled = false
    player.playlistMetadata = MediaItems.contextMetadata(PlaybackContext(PlaybackContextType.Album, album.id, album.title))
    player.prepare()
    player.play()
}
