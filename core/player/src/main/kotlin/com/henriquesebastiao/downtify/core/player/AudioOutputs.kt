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
    val failedDevice: Int? = null,
    // Display only. A paused or rebuilding AudioTrack cannot confirm a transfer.
    val lastRouted: Int? = null,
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
    private var previousLink: Int? = null
    private var pending = false
    private var failed = false
    private var failedDevice: Int? = null
    private val changes = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = refresh()
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = refresh()
    }
    private val playback = object : androidx.media3.common.Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            // A selection made while paused cannot be confirmed until the track starts.
            pending = isPlaying && preferred != null
            scheduleCheck()
            refresh()
        }
    }
    private val route = AudioRouting.OnRoutingChangedListener { if (it === track.get()) refresh() }
    private val check = Runnable { refresh(timedOut = true) }

    @UnstableApi
    internal fun connect(context: Context, engine: ExoPlayer) {
        GlassesControls.load(context)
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
        previousLink = null
        GlassesControls.received.value = ""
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
        failedDevice = null
        mutable.value = OutputState()
    }

    private fun outputs() = manager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty()
        .filter { it.type in mediaTypes }

    private fun scheduleCheck() {
        main.removeCallbacks(check)
        if (pending) main.postDelayed(check, 2500)
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    fun choose(id: Int?) {
        val engine = player ?: return
        val target = outputs().firstOrNull { it.id == id }
        failed = (id != null && target == null) || runCatching {
            engine.setPreferredAudioDevice(target)
        }.isFailure
        failedDevice = if (failed) id else null
        if (!failed) {
            preferred = id
            pending = engine.isPlaying && id != null
            scheduleCheck()
        }
        refresh()
    }

    /** Read the track again after a system transfer, even if the vendor missed its callback. */
    fun recheck() = refresh()

    @androidx.annotation.OptIn(UnstableApi::class)
    private fun refresh(timedOut: Boolean = false) {
        val engine = player ?: return
        val devices = outputs()
        val rows = devices.map { OutputDevice(it.id, it.productName.toString(), it.type) }
        val profile = GlassesControls.profile.value
        val link = profile.connected(rows)?.id
        // Only apply the saved choice on a new connection. A manual output switch wins.
        if (link != previousLink) {
            previousLink = link
            GlassesControls.received.value = ""
            if (link != null && profile.autoSelect && preferred != link) {
                choose(link)
                return
            }
        }
        val playing = engine.isPlaying
        val actual = if (playing) track.get()?.routedDevice?.id else null
        val requested = preferred
        if (failedDevice != null && actual == failedDevice) {
            failed = false
            failedDevice = null
        }
        if (requested != null) {
            val removed = devices.none { it.id == requested }
            val rejected = playing && actual != requested && timedOut && pending
            // If the user moved playback elsewhere after a successful transfer, follow Android.
            val moved = playing && !pending && actual != null && actual != requested
            if (removed || rejected || moved) {
                // A stale override can steal playback back from the system switcher on the next song.
                engine.setPreferredAudioDevice(null)
                preferred = null
                pending = false
                failed = rejected && !removed
                failedDevice = requested.takeIf { failed }
            }
        }
        if (!playing || actual == preferred) pending = false
        if (!pending) main.removeCallbacks(check)
        val lastRouted = (actual ?: mutable.value.lastRouted)?.takeIf { id -> devices.any { it.id == id } }
        mutable.value = OutputState(
            rows,
            preferred, actual, playing, pending, failed, failedDevice, lastRouted,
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
