package com.henriquesebastiao.downtify.core.player

import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Looper
import android.view.KeyEvent
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@androidx.annotation.OptIn(UnstableApi::class)
class GlassesControlsTest {
    private val glasses = OutputDevice(21, "Ray-Ban Meta", AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
    private val profile = GlassesProfile(glasses.name, autoSelect = true, bindings = mapOf(
        RemoteKey.NEXT to RemoteAction.FORWARD, RemoteKey.HOLD to RemoteAction.SHUFFLE,
    ))

    @Test fun onlyTheLinkedBluetoothRouteGetsBindings() {
        val state = OutputState(listOf(glasses), preferred = 21)
        assertTrue(profile.active(state))
        assertFalse(profile.active(state.copy(playing = true, routed = 15)))
        assertTrue(profile.active(state.copy(playing = true, routed = 21)))
        assertNull(profile.connected(listOf(glasses, glasses.copy(id = 22))))
        assertNull(profile.connected(listOf(glasses.copy(type = AudioDeviceInfo.TYPE_BUILTIN_SPEAKER))))
        assertNull(profile.connected(emptyList()))
    }

    @Test fun automaticReconnectRespectsManualSwitchAndDoesNotPlay() {
        val app = RuntimeEnvironment.getApplication()
        val manager = shadowOf(app.getSystemService(AudioManager::class.java)!!)
        val device = mockk<AudioDeviceInfo>(relaxed = true)
        every { device.id } returns glasses.id
        every { device.type } returns glasses.type
        every { device.productName } returns glasses.name
        manager.setOutputDevices(listOf(device))
        val player = mockk<ExoPlayer>(relaxed = true)
        GlassesControls.save(app, profile)
        AudioOutputs.connect(app, player)
        try {
            assertEquals(RemoteAction.SHUFFLE, GlassesControls.profile.value.action(RemoteKey.HOLD))
            assertEquals(glasses.id, AudioOutputs.state.value.preferred)
            assertNull(AudioOutputs.state.value.routed)
            AudioOutputs.choose(null)
            AudioOutputs.recheck()
            assertNull(AudioOutputs.state.value.preferred)
            manager.setOutputDevices(emptyList())
            AudioOutputs.recheck()
            manager.setOutputDevices(listOf(device))
            AudioOutputs.recheck()
            verify(exactly = 2) { player.setPreferredAudioDevice(device) }
            verify(exactly = 0) { player.play() }
        } finally {
            AudioOutputs.disconnect()
            GlassesControls.save(app, GlassesProfile())
        }
    }

    @Test fun recognisedKeysRunOnceAndUnmappedKeysUseAndroid() {
        val buttons = GlassesButtons()
        val actions = mutableListOf<RemoteAction>()
        fun event(key: Int, action: Int, time: Long, repeat: Int = 0) =
            buttons.dispatch(KeyEvent(0L, time, action, key, repeat), profile) { actions.add(it) }
        assertFalse(event(KeyEvent.KEYCODE_MEDIA_PREVIOUS, 0, 0))
        assertFalse(event(KeyEvent.KEYCODE_MEDIA_PLAY, 0, 0))
        assertTrue(event(KeyEvent.KEYCODE_MEDIA_NEXT, 0, 0))
        assertTrue(event(KeyEvent.KEYCODE_MEDIA_NEXT, 1, 50))
        val play = KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        event(play, 0, 0)
        event(play, 1, 90)
        event(play, 0, 0)
        event(play, 0, 550, 1)
        event(play, 0, 740, 2)
        event(play, 1, 800)
        event(play, 0, 0)
        shadowOf(Looper.getMainLooper()).idleFor(4, TimeUnit.SECONDS)
        assertEquals(listOf(RemoteAction.FORWARD, RemoteAction.TOGGLE, RemoteAction.SHUFFLE, RemoteAction.TOGGLE), actions)
    }

    @Test fun smartActionAppliesOnlyToTheLinkedRouteAndColdToggleFallsThroughToMedia3() {
        val app = RuntimeEnvironment.getApplication()
        val manager = shadowOf(app.getSystemService(AudioManager::class.java)!!)
        val device = mockk<AudioDeviceInfo>(relaxed = true)
        every { device.id } returns glasses.id
        every { device.type } returns glasses.type
        every { device.productName } returns glasses.name
        manager.setOutputDevices(listOf(device))
        val player = mockk<ExoPlayer>(relaxed = true)
        GlassesControls.save(app, profile.copy(bindings = RemoteKey.entries.associateWith { RemoteAction.SMART }))
        AudioOutputs.connect(app, player)
        val buttons = GlassesButtons()
        val calls = mutableListOf<() -> Boolean>()
        fun send(key: Int, action: Int, time: Long, repeat: Int = 0): Boolean {
            val event = KeyEvent(0L, time, action, key, repeat)
            val intent = Intent(Intent.ACTION_MEDIA_BUTTON).putExtra(Intent.EXTRA_KEY_EVENT, event)
            return buttons.handle(intent, player) { calls.add(it) }
        }
        try {
            assertFalse(send(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.ACTION_DOWN, 0L))
            assertFalse(send(KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.ACTION_DOWN, 0L))
            every { player.mediaItemCount } returns 2
            for (key in listOf(KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)) {
                assertTrue(send(key, KeyEvent.ACTION_DOWN, 0L))
                assertTrue(send(key, KeyEvent.ACTION_DOWN, 650L, 1))
                assertTrue(send(key, KeyEvent.ACTION_UP, 900L))
            }
            assertEquals(3, calls.size)
            assertTrue(calls.all { it() })
            manager.setOutputDevices(emptyList())
            AudioOutputs.recheck()
            assertFalse(calls.any { it() })
            assertFalse(send(KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.ACTION_DOWN, 0L))
            assertEquals(3, calls.size)
        } finally {
            buttons.clear()
            AudioOutputs.disconnect()
            GlassesControls.save(app, GlassesProfile())
        }
    }

    @Test fun aLongPressWithoutRepeatWaitsForReleaseAndRunsOnce() {
        val buttons = GlassesButtons()
        val actions = mutableListOf<RemoteAction>()
        val play = KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        buttons.dispatch(KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN, play, 0), profile) { actions.add(it) }
        shadowOf(Looper.getMainLooper()).idleFor(1500, TimeUnit.MILLISECONDS)
        assertTrue(actions.isEmpty())
        buttons.dispatch(KeyEvent(0L, 1500L, KeyEvent.ACTION_UP, play, 0), profile) { actions.add(it) }
        shadowOf(Looper.getMainLooper()).idleFor(4, TimeUnit.SECONDS)
        assertEquals(listOf(RemoteAction.SHUFFLE), actions)
        assertEquals(RemoteKey.HOLD.label, GlassesControls.lastButton.value)
    }

    @Test fun explicitPauseCancelsDelayedToggleEvenIfTheReleaseArrivesLate() {
        val buttons = GlassesButtons()
        val actions = mutableListOf<RemoteAction>()
        val play = KeyEvent.KEYCODE_HEADSETHOOK
        buttons.dispatch(KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN, play, 0), profile) { actions.add(it) }
        assertFalse(buttons.dispatch(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE), profile) { actions.add(it) })
        buttons.dispatch(KeyEvent(0L, 80L, KeyEvent.ACTION_UP, play, 0), profile) { actions.add(it) }
        shadowOf(Looper.getMainLooper()).idleFor(4, TimeUnit.SECONDS)
        assertTrue(actions.isEmpty())
    }

    @Test fun stateChangesAndCancelledReleasesCannotRestartPlayback() {
        val buttons = GlassesButtons()
        val actions = mutableListOf<RemoteAction>()
        val play = KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        fun send(key: KeyEvent) = buttons.dispatch(key, profile) { actions.add(it) }
        send(KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN, play, 0))
        send(KeyEvent.changeFlags(KeyEvent(0L, 600L, KeyEvent.ACTION_UP, play, 0), KeyEvent.FLAG_CANCELED))
        send(KeyEvent(800L, 800L, KeyEvent.ACTION_DOWN, play, 0))
        send(KeyEvent(0L, 900L, KeyEvent.ACTION_UP, play, 0))
        buttons.onEvents(mockk<Player>(), Player.Events(androidx.media3.common.FlagSet.Builder()
            .add(Player.EVENT_PLAY_WHEN_READY_CHANGED).build()))
        shadowOf(Looper.getMainLooper()).idleFor(4, TimeUnit.SECONDS)
        assertTrue(actions.isEmpty())
    }

    @Test fun resumePreparesAnIdleQueueWithoutTogglingOffOrPlayingAnEmptyQueue() {
        val player = mockk<Player>(relaxed = true)
        every { player.mediaItemCount } returns 0
        assertFalse(resumeQueue(player))
        every { player.mediaItemCount } returns 3
        every { player.playbackState } returns Player.STATE_IDLE
        assertTrue(resumeQueue(player))
        every { player.playbackState } returns Player.STATE_READY
        assertTrue(resumeQueue(player))
        verify(exactly = 1) { player.prepare() }
        verify(exactly = 2) { player.play() }
        verify(exactly = 0) { player.pause() }
    }
}
