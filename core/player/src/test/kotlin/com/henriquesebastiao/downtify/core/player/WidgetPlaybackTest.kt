package com.henriquesebastiao.downtify.core.player

import android.os.Looper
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
