package com.henriquesebastiao.downtify.core.player

import android.media.AudioDeviceInfo
import android.media.AudioManager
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
