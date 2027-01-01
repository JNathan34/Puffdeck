package com.henriquesebastiao.downtify.core.player

import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.os.Handler
import android.os.Bundle
import android.os.Looper
import android.view.KeyEvent
import androidx.media3.common.Player
import androidx.media3.session.SessionCommand
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal val resumeCommand = SessionCommand("uk.plexpoint.puffdeck.RESUME_QUEUE", Bundle.EMPTY)

internal fun resumeQueue(player: Player): Boolean {
    if (player.mediaItemCount == 0) return false
    if (player.playbackState == Player.STATE_ENDED) player.seekToDefaultPosition()
    if (player.playbackState == Player.STATE_IDLE) player.prepare()
    player.play()
    return true
}

val OutputDevice.bluetoothMedia: Boolean get() = type in setOf(
    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER,
)

enum class RemoteKey(val label: String) {
    NEXT("Next button"), PREVIOUS("Previous button"), HOLD("Hold play / pause")
}

enum class RemoteAction(val label: String) {
    SYSTEM("Standard"), TOGGLE("Play / pause"), NEXT("Next song"), PREVIOUS("Previous song"),
    RESTART("Restart song"), BACK("Back 15 seconds"), FORWARD("Forward 30 seconds"), SHUFFLE("Toggle shuffle");

    internal fun run(player: Player) {
        when (this) {
            SYSTEM -> Unit
            TOGGLE -> if (player.playWhenReady && player.playbackState != Player.STATE_ENDED) player.pause() else resumeQueue(player)
            NEXT -> player.seekToNextMediaItem()
            PREVIOUS -> player.seekToPreviousMediaItem()
            RESTART -> player.seekTo(0)
            BACK -> player.seekTo((player.currentPosition - 15_000).coerceAtLeast(0))
            FORWARD -> player.seekTo((player.currentPosition + 30_000).coerceAtMost(player.duration.takeIf { it > 0 } ?: Long.MAX_VALUE))
            SHUFFLE -> player.shuffleModeEnabled = !player.shuffleModeEnabled
        }
    }
}

data class GlassesProfile(
    val name: String = "",
    val autoSelect: Boolean = false,
    val bindings: Map<RemoteKey, RemoteAction> = emptyMap(),
) {
    // Android may change IDs after a reconnect. Never guess between identically named outputs.
    fun connected(devices: List<OutputDevice>): OutputDevice? = if (name.isBlank()) null
        else devices.singleOrNull { it.bluetoothMedia && it.name == name }

    fun active(state: OutputState): Boolean {
        val device = connected(state.devices) ?: return false
        return device.id == (if (state.playing) state.routed else state.preferred ?: state.lastRouted)
    }

    fun action(key: RemoteKey) = bindings[key] ?: RemoteAction.SYSTEM
}

/** Routing preferences belong to this phone. No address, account token or listening history is stored. */
object GlassesControls {
    private const val STORE = "glasses_controls"
    private val current = MutableStateFlow(GlassesProfile())
    val profile = current.asStateFlow()
    internal val received = MutableStateFlow("")
    val lastButton = received.asStateFlow()

    fun load(context: Context) {
        val prefs = context.getSharedPreferences(STORE, Context.MODE_PRIVATE)
        current.value = GlassesProfile(
            prefs.getString("name", "").orEmpty(), prefs.getBoolean("auto", false),
            RemoteKey.entries.associateWith { key ->
                RemoteAction.entries.firstOrNull { it.name == prefs.getString(key.name, null) } ?: RemoteAction.SYSTEM
            },
        )
    }

    fun save(context: Context, value: GlassesProfile) {
        val editor = context.getSharedPreferences(STORE, Context.MODE_PRIVATE).edit().clear()
        if (value.name.isNotBlank()) {
            editor.putString("name", value.name).putBoolean("auto", value.autoSelect)
            value.bindings.forEach { (key, action) -> editor.putString(key.name, action.name) }
        }
        editor.apply()
        if (current.value.name != value.name) received.value = ""
        current.value = value
    }
}

/** Handles only media keys Android actually forwards. Meta's own gestures are never intercepted. */
internal class GlassesButtons {
    private val handler = Handler(Looper.getMainLooper())
    private var pending: Runnable? = null
    private var held = false

    fun clear() {
        pending?.let(handler::removeCallbacks)
        pending = null
        held = false
    }

    @Suppress("DEPRECATION")
    fun handle(intent: Intent, player: Player): Boolean {
        if (intent.action != Intent.ACTION_MEDIA_BUTTON) return false
        val event = intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT) as? KeyEvent ?: return false
        val profile = GlassesControls.profile.value
        if (!profile.active(AudioOutputs.state.value)) {
            clear()
            return false
        }
        return dispatch(event, profile) { action ->
            if (profile == GlassesControls.profile.value && profile.active(AudioOutputs.state.value)) action.run(player)
        }
    }

    internal fun dispatch(event: KeyEvent, profile: GlassesProfile, apply: (RemoteAction) -> Unit): Boolean {
        val key = when (event.keyCode) {
            KeyEvent.KEYCODE_MEDIA_NEXT -> RemoteKey.NEXT
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> RemoteKey.PREVIOUS
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK -> RemoteKey.HOLD
            else -> {
                if (event.action == KeyEvent.ACTION_DOWN) when (event.keyCode) {
                    KeyEvent.KEYCODE_MEDIA_PLAY -> GlassesControls.received.value = "Play"
                    KeyEvent.KEYCODE_MEDIA_PAUSE -> GlassesControls.received.value = "Pause"
                }
                return false
            }
        }
        if (event.action == KeyEvent.ACTION_DOWN) {
            GlassesControls.received.value = if (key == RemoteKey.HOLD) "Play / pause" else key.label
        }
        val binding = profile.action(key)
        if (binding == RemoteAction.SYSTEM) return false
        if (key != RemoteKey.HOLD) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) apply(binding)
            return true
        }
        // A headset may send only DOWN. Fall back to a plain tap if no UP or repeat arrives.
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            clear()
            val tap = Runnable { pending = null; apply(RemoteAction.TOGGLE) }
            pending = tap
            handler.postDelayed(tap, 950)
        } else if (pending != null && !event.isCanceled &&
            (event.isLongPress || event.eventTime - event.downTime >= 500)) {
            clear()
            held = true
            GlassesControls.received.value = key.label
            apply(binding)
        }
        if (event.action == KeyEvent.ACTION_UP) {
            if (!event.isCanceled && !held && pending != null) apply(RemoteAction.TOGGLE)
            clear()
        }
        return true
    }
}
