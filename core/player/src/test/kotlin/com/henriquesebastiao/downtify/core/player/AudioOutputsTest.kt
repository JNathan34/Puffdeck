package com.henriquesebastiao.downtify.core.player

import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioTrack
import io.mockk.every
import java.util.concurrent.TimeUnit
import android.os.Looper
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.AudioDeviceInfoBuilder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@androidx.annotation.OptIn(UnstableApi::class)
class AudioOutputsTest {
    @Test
    fun headsetKeepsPlayingUntilSpeakerIsConfirmedAndFailedPreferenceIsCleared() {
        val context = RuntimeEnvironment.getApplication()
        val manager = shadowOf(context.getSystemService(AudioManager::class.java)!!)
        val phone = mockk<AudioDeviceInfo>(relaxed = true)
        val headset = mockk<AudioDeviceInfo>(relaxed = true)
        every { phone.id } returns 7
        every { phone.type } returns AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
        every { phone.productName } returns "Phone"
        every { headset.id } returns 11
        every { headset.type } returns AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
        every { headset.productName } returns "Arctis Nova Pro Wireless"
        manager.setOutputDevices(listOf(phone, headset))
        val player = mockk<ExoPlayer>(relaxed = true)
        val audio = mockk<AudioTrack>(relaxed = true)
        var route = headset
        every { audio.routedDevice } answers { route }
        every { player.isPlaying } returns true
        val main = shadowOf(Looper.getMainLooper())
        AudioOutputs.connect(context, player)
        try {
            AudioOutputs.observe(audio)
            main.idle()
            AudioOutputs.choose(phone.id)
            verify { player.setPreferredAudioDevice(phone) }
            assertTrue(AudioOutputs.state.value.pending)
            main.idleFor(1600, TimeUnit.MILLISECONDS)
            assertTrue(AudioOutputs.state.value.pending)
            assertEquals(headset.id, AudioOutputs.state.value.routed)
            main.idleFor(1000, TimeUnit.MILLISECONDS)
            verify(exactly = 1) { player.setPreferredAudioDevice(null) }
            assertNull(AudioOutputs.state.value.preferred)
            assertEquals(phone.id, AudioOutputs.state.value.failedDevice)
            assertEquals(headset.id, AudioOutputs.state.value.routed)
            route = phone
            AudioOutputs.recheck()
            assertFalse(AudioOutputs.state.value.failed)
            assertEquals(phone.id, AudioOutputs.state.value.routed)

            // Rapid taps must cancel the older deadline. A delayed success keeps the new preference.
            AudioOutputs.choose(headset.id)
            main.idleFor(1200, TimeUnit.MILLISECONDS)
            AudioOutputs.choose(null)
            main.idleFor(1500, TimeUnit.MILLISECONDS)
            assertFalse(AudioOutputs.state.value.failed)
            AudioOutputs.choose(headset.id)
            main.idleFor(1800, TimeUnit.MILLISECONDS)
            route = headset
            main.idleFor(800, TimeUnit.MILLISECONDS)
            assertEquals(headset.id, AudioOutputs.state.value.preferred)
            assertEquals(headset.id, AudioOutputs.state.value.routed)
            assertFalse(AudioOutputs.state.value.pending)
        } finally {
            AudioOutputs.disconnect()
        }
    }

    @Test
    fun pauseAndTrackRecreationKeepOnlyTheLastConnectedRouteForDisplay() {
        val context = RuntimeEnvironment.getApplication()
        val manager = shadowOf(context.getSystemService(AudioManager::class.java)!!)
        val phone = mockk<AudioDeviceInfo>(relaxed = true)
        val buds = mockk<AudioDeviceInfo>(relaxed = true)
        every { phone.id } returns 7
        every { phone.type } returns AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
        every { buds.id } returns 11
        every { buds.type } returns AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
        manager.setOutputDevices(listOf(phone, buds))
        val player = mockk<ExoPlayer>(relaxed = true)
        val audio = mockk<AudioTrack>(relaxed = true)
        var playing = true
        var route: AudioDeviceInfo? = phone
        every { player.isPlaying } answers { playing }
        every { audio.routedDevice } answers { route }
        AudioOutputs.connect(context, player)
        try {
            AudioOutputs.observe(audio)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(phone.id, AudioOutputs.state.value.routed)
            playing = false
            route = null
            AudioOutputs.recheck()
            assertNull(AudioOutputs.state.value.routed)
            assertEquals(phone.id, AudioOutputs.state.value.lastRouted)
            playing = true
            AudioOutputs.recheck()
            assertEquals(phone.id, AudioOutputs.state.value.lastRouted)
            route = buds
            AudioOutputs.recheck()
            playing = false
            AudioOutputs.recheck()
            assertEquals(buds.id, AudioOutputs.state.value.lastRouted)
            manager.setOutputDevices(listOf(phone))
            AudioOutputs.recheck()
            assertNull(AudioOutputs.state.value.lastRouted)
            manager.setOutputDevices(listOf(phone, buds))
            AudioOutputs.recheck()
            assertNull(AudioOutputs.state.value.lastRouted)
        } finally {
            AudioOutputs.disconnect()
        }
        assertEquals(OutputState(), AudioOutputs.state.value)
    }

    @Test
    fun disconnectRestoresAutomaticAndStaleSelectionsAreRejected() {
        val context = RuntimeEnvironment.getApplication()
        val manager = shadowOf(context.getSystemService(AudioManager::class.java)!!)
        val buds = AudioDeviceInfoBuilder.newBuilder().setType(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP).build()
        val earpiece = AudioDeviceInfoBuilder.newBuilder().setType(AudioDeviceInfo.TYPE_BUILTIN_EARPIECE).build()
        manager.setOutputDevices(listOf(buds, earpiece))
        val player = mockk<ExoPlayer>(relaxed = true)
        AudioOutputs.connect(context, player)
        try {
            assertEquals(listOf(buds.type), AudioOutputs.state.value.devices.map { it.type })
            AudioOutputs.choose(buds.id)
            verify { player.setPreferredAudioDevice(buds) }
            assertEquals(buds.id, AudioOutputs.state.value.preferred)
            assertNull(AudioOutputs.state.value.routed)

            manager.removeOutputDevice(buds, true)
            shadowOf(Looper.getMainLooper()).idle()
            verify { player.setPreferredAudioDevice(null) }
            assertNull(AudioOutputs.state.value.preferred)
            AudioOutputs.choose(buds.id)
            assertTrue(AudioOutputs.state.value.failed)
            AudioOutputs.choose(null)
            assertFalse(AudioOutputs.state.value.failed)
        } finally {
            AudioOutputs.disconnect()
        }
        assertEquals(OutputState(), AudioOutputs.state.value)
    }
}
