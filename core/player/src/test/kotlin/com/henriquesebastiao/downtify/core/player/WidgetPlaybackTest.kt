package com.henriquesebastiao.downtify.core.player

import android.os.Looper
import com.henriquesebastiao.downtify.core.model.Album
import com.henriquesebastiao.downtify.core.model.PlaybackContextType
import com.henriquesebastiao.downtify.core.model.Track
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.henriquesebastiao.downtify.core.data.playback.PlaybackRepository
import com.henriquesebastiao.downtify.core.data.playback.playbackOwner
import com.henriquesebastiao.downtify.core.model.PlaybackSnapshot
import com.henriquesebastiao.downtify.core.model.SavedPlaybackItem
import com.henriquesebastiao.downtify.core.network.session.Session
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WidgetPlaybackTest {
    private val song = Track(
        id = "one", file = "one.flac", title = "Part Â· One", artist = "Artist",
        artists = listOf("Artist"), album = "Album", albumArtist = "Artist",
        albumId = "album", artistId = "artist", trackNumber = 1, year = "2026",
        duration = 123.0, codec = "flac", bitrate = 900_000, sampleRate = 44_100, channels = 2,
        size = 100, added = 0, hasCover = false, playlists = emptyList(),
    )

    @Test fun albumTileAndSongSelectionRespectPlaybackMode() {
        val player = ExoPlayer.Builder(RuntimeEnvironment.getApplication()).setLooper(Looper.getMainLooper()).build()
        try {
            val album = Album("album", "Title", "Artist", "artist", "2026", listOf(song, song.copy(id = "two")), 1)
            playWidgetAlbum(player, album, "https://fixture.test")
            assertEquals("one", player.currentMediaItem?.mediaId)
            assertEquals("two", player.getMediaItemAt(1).mediaId)
            assertEquals(PlaybackContextType.Album, MediaItems.contextOf(player.playlistMetadata)?.type)
            assertEquals(Player.REPEAT_MODE_OFF, player.repeatMode)
            assertFalse(player.shuffleModeEnabled)
            assertEquals(true, player.playWhenReady)

            WidgetAction.MODE.applyTo(player)
            playWidgetAlbum(player, album, "https://fixture.test")
            assertEquals(true, player.shuffleModeEnabled)
            assertEquals(2, PlayOrder.fromCurrent(player).size)
            player.setMusicQueue(album.tracks.map { MediaItems.from(it, "https://fixture.test") }, 1)
            assertEquals("two", player.currentMediaItem?.mediaId)
            assertEquals(true, player.shuffleModeEnabled)
            WidgetAction.MODE.applyTo(player)
            playWidgetAlbum(player, album, "https://fixture.test")
            assertEquals(Player.REPEAT_MODE_ONE, player.repeatMode)
            assertFalse(player.shuffleModeEnabled)
        } finally {
            player.release()
        }
    }

    @Test
    fun coldSnapshotAndPlayerEventsReflectTheSameQueue() = runTest {
        val app = RuntimeEnvironment.getApplication()
        val session = Session("https://fixture.test", "server", "Test", "device", "fixture")
        val repository = mockk<PlaybackRepository>()
        val items = listOf(SavedPlaybackItem("one", "First", "A"), SavedPlaybackItem("two", "Second", "B"))
        coEvery { repository.load(session.playbackOwner) } returns PlaybackSnapshot(items, 1, 0)
        val widgets = WidgetPlayback(app, repository)
        val saved = checkNotNull(widgets.saved(session.playbackOwner, session.baseUrl))
        assertEquals("two", saved.item?.mediaId)
        assertFalse(saved.playing)
        assertFalse(saved.hasNext)
        val player = ExoPlayer.Builder(app).setLooper(Looper.getMainLooper()).build()
        try {
            player.setMediaItems(items.map { MediaItems.restored(it, session.baseUrl) }, 1, 0)
            widgets.attach(player, session.playbackOwner)
            assertEquals(saved.item?.mediaId, widgets.live.value?.item?.mediaId)
            WidgetAction.PREVIOUS.applyTo(player)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals("one", widgets.live.value?.item?.mediaId)
            WidgetAction.NEXT.applyTo(player)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals("two", widgets.live.value?.item?.mediaId)
            WidgetAction.MODE.applyTo(player)
            assertEquals(true, player.shuffleModeEnabled)
            WidgetAction.MODE.applyTo(player)
            assertEquals(Player.REPEAT_MODE_ONE, player.repeatMode)
            WidgetAction.MODE.applyTo(player)
            assertEquals(Player.REPEAT_MODE_OFF, player.repeatMode)
            WidgetAction.TOGGLE.applyTo(player)
            assertEquals(true, player.playWhenReady)
            WidgetAction.TOGGLE.applyTo(player)
            assertFalse(player.playWhenReady)
            widgets.detach()
            assertEquals(null, widgets.live.value)
        } finally {
            player.release()
        }
    }
}
