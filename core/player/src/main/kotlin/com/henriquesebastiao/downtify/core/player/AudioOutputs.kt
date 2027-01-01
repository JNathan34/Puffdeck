package com.henriquesebastiao.downtify.core.player

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioRouting
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import java.lang.ref.WeakReference
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class OutputDevice(val id: Int, val name: String, val type: Int)
data class OutputState(
    val devices: List<OutputDevice> = emptyList(),
    val preferred: Int? = null,
    val routed: Int? = null,
    val playing: Boolean = false,
    val pending: Boolean = false,
    val failed: Boolean = false,
)

/** Owned by PlaybackService. A preference is not proof of where Android routed playback. */
object AudioOutputs {
    private val mutable = MutableStateFlow(OutputState())
    val state = mutable.asStateFlow()
    private val main = Handler(Looper.getMainLooper())
    private var manager: AudioManager? = null
    private var player: ExoPlayer? = null
    private var track = WeakReference<AudioTrack>(null)
    private var preferred: Int? = null
    private var pending = false
    private var failed = false
    private val changes = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = refresh()
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = refresh()
    }
    private val playback = object : androidx.media3.common.Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            refresh()
            if (isPlaying) scheduleCheck()
        }
    }
    private val route = AudioRouting.OnRoutingChangedListener { if (it === track.get()) refresh() }
    private val check = Runnable {
        pending = false
        refresh()
    }

    @UnstableApi
    internal fun connect(context: Context, engine: ExoPlayer) {
        manager = context.getSystemService(AudioManager::class.java)
        player = engine
        engine.addListener(playback)
        manager?.registerAudioDeviceCallback(changes, main)
        refresh()
    }

    internal fun observe(audio: AudioTrack) {
        main.post {
            if (player == null) return@post
            track.get()?.removeOnRoutingChangedListener(route)
            track = WeakReference(audio)
            audio.addOnRoutingChangedListener(route, main)
            refresh()
        }
    }

    internal fun disconnect() {
        main.removeCallbacks(check)
        manager?.unregisterAudioDeviceCallback(changes)
        player?.removeListener(playback)
        track.get()?.removeOnRoutingChangedListener(route)
        track.clear()
        manager = null
        player = null
        preferred = null
        pending = false
        failed = false
        mutable.value = OutputState()
    }

    private fun outputs() = manager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty()
        .filter { it.type in mediaTypes }

    private fun scheduleCheck() {
        main.removeCallbacks(check)
        main.postDelayed(check, 1500)
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    fun choose(id: Int?) {
        val engine = player ?: return
        val target = outputs().firstOrNull { it.id == id }
        if (id != null && target == null) {
            failed = true
        } else {
            failed = runCatching { engine.setPreferredAudioDevice(target) }.isFailure
            if (!failed) {
                preferred = id
                pending = engine.isPlaying && id != null
                scheduleCheck()
            }
        }
        refresh()
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    private fun refresh() {
        val engine = player ?: return
        val devices = outputs()
        if (preferred != null && devices.none { it.id == preferred }) {
            engine.setPreferredAudioDevice(null)
            preferred = null
            pending = false
            failed = false
        }
        val playing = engine.isPlaying
        val actual = if (playing) track.get()?.routedDevice?.id else null
        if (!playing || actual == preferred) pending = false
        mutable.value = OutputState(
            devices.map { OutputDevice(it.id, it.productName.toString(), it.type) },
            preferred, actual, playing, pending, failed,
        )
    }

    // Exclude voice-call-only SCO, earpiece, internal buses, recording and virtual capture ports.
    private val mediaTypes = setOf(
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER, AudioDeviceInfo.TYPE_HEARING_AID,
        AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_ACCESSORY,
        AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_HDMI, AudioDeviceInfo.TYPE_HDMI_ARC, AudioDeviceInfo.TYPE_HDMI_EARC,
        AudioDeviceInfo.TYPE_DOCK, AudioDeviceInfo.TYPE_LINE_ANALOG, AudioDeviceInfo.TYPE_LINE_DIGITAL,
        AudioDeviceInfo.TYPE_AUX_LINE, AudioDeviceInfo.TYPE_IP,
    )
}
