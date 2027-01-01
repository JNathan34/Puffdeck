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
internal val smartCommand = SessionCommand("uk.plexpoint.puffdeck.RESUME_OR_SWITCH_PLAYLIST", Bundle.EMPTY)
internal val spokenCommand = SessionCommand("uk.plexpoint.puffdeck.PLAY_LIBRARY_REQUEST", Bundle.EMPTY)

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
    SYSTEM("Standard"), SMART("Resume or switch playlist"), TOGGLE("Play / pause"), NEXT("Next song"), PREVIOUS("Previous song"),
    RESTART("Restart song"), BACK("Back 15 seconds"), FORWARD("Forward 30 seconds"), SHUFFLE("Toggle shuffle");

    internal fun run(player: Player, smart: () -> Unit) {
        when (this) {
            SYSTEM -> Unit
            SMART -> smart()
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
internal class GlassesButtons : Player.Listener {
    private val handler = Handler(Looper.getMainLooper())
    private class Press(event: KeyEvent, val apply: (RemoteAction) -> Unit) {
        val code = event.keyCode
        val device = event.deviceId
        val start = event.downTime
    }
    private var pending: Press? = null
    private val fallback = Runnable { finish(RemoteAction.TOGGLE) }

    // Another controller, an account change or loss of audio focus can supersede a press.
    override fun onEvents(player: Player, events: Player.Events) {
        if (events.containsAny(Player.EVENT_PLAY_WHEN_READY_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION,
                Player.EVENT_PLAYBACK_SUPPRESSION_REASON_CHANGED)) clear()
    }

    fun clear() {
        handler.removeCallbacks(fallback)
        pending = null
    }

    private fun finish(action: RemoteAction) {
        val press = pending ?: return
        clear()
        press.apply(action)
    }

    @Suppress("DEPRECATION")
    fun handle(intent: Intent, player: Player, smart: (stillActive: () -> Boolean) -> Unit): Boolean {
        if (intent.action != Intent.ACTION_MEDIA_BUTTON) return false
        val event = intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT) as? KeyEvent ?: return false
        val profile = GlassesControls.profile.value
        val output = AudioOutputs.state.value
        // A cold media-button start needs Media3's onPlaybackResumption. The key-up
        // may never reach this process, and the saved queue may still be loading.
        val toggle = event.keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || event.keyCode == KeyEvent.KEYCODE_HEADSETHOOK
        if (!profile.active(output) || (toggle && player.mediaItemCount == 0)) {
            clear()
            return false
        }
        val linkedId = profile.connected(output.devices)?.id
        fun stillActive(): Boolean {
            val now = AudioOutputs.state.value
            return profile == GlassesControls.profile.value && linkedId == profile.connected(now.devices)?.id &&
                profile.active(now)
        }
        return dispatch(event, profile) { action ->
            if (stillActive()) action.run(player) { smart(::stillActive) }
        }
    }

    internal fun dispatch(event: KeyEvent, profile: GlassesProfile, apply: (RemoteAction) -> Unit): Boolean {
        val down = event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0
        if (down) clear()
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
        if (down) {
            GlassesControls.received.value = if (key == RemoteKey.HOLD) "Play / pause" else key.label
        }
        val binding = profile.action(key)
        if (binding == RemoteAction.SYSTEM) return false
        if (key != RemoteKey.HOLD) {
            if (down) apply(binding)
            return true
        }
        if (down) {
            pending = Press(event, apply)
            // Some devices send UP after a long hold without repeats. Only fall back
            // to a tap if the controller never supplies the rest of a normal press.
            handler.postDelayed(fallback, 3000)
            return true
        }
        val press = pending ?: return true
        if (press.code != event.keyCode || press.device != event.deviceId || press.start != event.downTime) return true
        when {
            event.isCanceled -> clear()
            event.isLongPress || event.eventTime - press.start >= 500 -> {
                GlassesControls.received.value = key.label
                finish(binding)
            }
            event.action == KeyEvent.ACTION_UP -> finish(RemoteAction.TOGGLE)
        }
        return true
    }
}
