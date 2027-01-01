package com.henriquesebastiao.downtify.feature.settings

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.widget.Toast
import androidx.annotation.RequiresApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.henriquesebastiao.downtify.core.data.listens.accountOwner
import com.henriquesebastiao.downtify.core.network.session.SessionStore
import com.henriquesebastiao.downtify.core.player.PlayerController
import com.meta.wearable.dat.core.Wearables
import com.meta.wearable.dat.core.selectors.AutoDeviceSelector
import com.meta.wearable.dat.core.session.DeviceSessionState
import com.meta.wearable.dat.core.types.Permission
import com.meta.wearable.dat.core.types.PermissionStatus
import com.meta.wearable.dat.core.types.RegistrationState
import com.meta.wearable.dat.speech.Speech
import com.meta.wearable.dat.speech.addSpeech
import com.meta.wearable.dat.speech.removeSpeech
import com.meta.wearable.dat.speech.types.SpeechState
import com.meta.wearable.dat.speech.types.TranscriptionResult
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

internal enum class RequestStage { Preparing, Listening, Finding }

/** Only process the first completed command. Never send a partial transcript to the player. */
internal fun TranscriptionResult.musicCommand(): String? {
    if (!isFinal || (confidence != -1f && confidence !in 0.5f..1f)) return null
    val phrase = text.trim().trimEnd('.', '?', '!')
    return phrase.takeIf { it.startsWith("play ", ignoreCase = true) && it.length > 5 }
}

@RequiresApi(29)
internal class GlassesRequests(
    private val app: Context,
    private val sessions: SessionStore,
    private val player: PlayerController,
    private val scope: CoroutineScope,
    private val available: () -> Boolean,
) {
    private val prefs = app.getSharedPreferences("wearables", Context.MODE_PRIVATE)
    private var autoOwner by mutableStateOf(prefs.getString("voiceOwner", null))
    private var job: Job? = null
    val busy get() = job?.isCompleted == false
    var stage by mutableStateOf<RequestStage?>(null)
        private set

    // Local permission preference only. No account tokens, transcripts or audio on disk.
    private fun owner() = sessions.current?.let {
        UUID.nameUUIDFromBytes(it.accountOwner.toByteArray()).toString()
    }

    val enabled get() = autoOwner != null && autoOwner == owner()

    fun enable() {
        autoOwner = owner() ?: return
        prefs.edit().putString("voiceOwner", autoOwner).apply()
    }

    fun disable() {
        cancel()
        autoOwner = null
        prefs.edit().remove("voiceOwner").apply()
    }

    fun cancel() { job?.cancel() }

    suspend fun onVoiceLaunch() {
        if (autoOwner == null || !scope.isActive) return
        withContext(Dispatchers.IO) { sessions.ensureLoaded() }
        if (enabled) start()
    }

    private fun message(text: String) = Toast.makeText(app, text, Toast.LENGTH_SHORT).show()

    fun start() {
        if (busy) return
        if (!available()) return message("Check your glasses connection and stop any active remote.")
        if (player.inRoom) return message("Leave the listening room to request music.")
        val token = sessions.current?.token ?: return
        job = scope.launch {
            stage = RequestStage.Preparing
            try {
                val command = coroutineScope {
                    val signedOut = launch {
                        sessions.session.first { it?.token != token }
                        this@coroutineScope.cancel()
                    }
                    try {
                        requestFromGlasses {
                            stage = RequestStage.Listening
                            // Brief cue on the media output so the wearer needn't watch the screen.
                            launch(Dispatchers.IO) {
                                val tone = runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 35) }.getOrNull()
                                try {
                                    runCatching { tone?.startTone(ToneGenerator.TONE_PROP_BEEP, 110) }
                                    delay(170)
                                } finally {
                                    tone?.release()
                                }
                            }
                        }
                    } finally {
                        signedOut.cancel()
                    }
                }
                ensureActive()
                if (command == null) {
                    message("Try saying “Play” followed by a song or playlist.")
                } else if (sessions.current?.token == token && !player.inRoom && available()) {
                    stage = RequestStage.Finding
                    if (withTimeoutOrNull(15_000) { player.playSpokenRequest(command) } != true) {
                        message("No clear match in your library. Try a title and artist.")
                    }
                }
            } catch (_: TimeoutCancellationException) {
                message("No request heard. Try again when your glasses are ready.")
            } catch (error: CancellationException) {
                throw error
            } catch (_: MicDenied) {
                autoOwner = null
                prefs.edit().remove("voiceOwner").apply()
                message("Allow glasses microphone access in Meta AI.")
            } catch (_: Exception) {
                message("Check your glasses and speech access in Meta AI.")
            } finally {
                stage = null
            }
        }
    }
}

private class MicDenied : Exception()

/** Separate from Android's microphone. DAT supplies on-glasses transcription only. */
@RequiresApi(29)
internal suspend fun requestFromGlasses(ready: () -> Unit): String? = withTimeout(20_000) {
    Wearables.registrationState.first { it == RegistrationState.REGISTERED }
    if (Wearables.checkPermissionStatus(Permission.MICROPHONE).getOrThrow() != PermissionStatus.Granted) {
        throw MicDenied()
    }
    val session = Wearables.createSession(AutoDeviceSelector()).getOrThrow()
    var speech: Speech? = null
    try {
        coroutineScope {
            val failure = launch {
                session.errors.first()
                error("Glasses disconnected")
            }
            try {
                session.start()
                val started = session.state.first {
                    it == DeviceSessionState.STARTED || it == DeviceSessionState.STOPPED || it == DeviceSessionState.PAUSED
                }
                check(started == DeviceSessionState.STARTED)
                val ended = launch {
                    session.state.first { it != DeviceSessionState.STARTED }
                    error("Glasses session ended")
                }
                try {
                    val input = session.addSpeech().getOrThrow()
                    speech = input
                    input.start().getOrThrow()
                    listenOnce(input, ready)
                } finally {
                    ended.cancel()
                }
            } finally {
                failure.cancel()
            }
        }
    } finally {
        speech?.let {
            runCatching { it.stop() }
            runCatching { session.removeSpeech() }
        }
        runCatching { session.stop() }
    }
}

internal suspend fun listenOnce(input: Speech, ready: () -> Unit): String? = coroutineScope {
    val failure = launch {
        input.errors.filterNotNull().first()
        error("Speech unavailable")
    }
    try {
        input.state.first { it == SpeechState.STARTED }
        val ended = launch {
            input.state.first { it != SpeechState.STARTED }
            error("Speech stopped")
        }
        try {
            ready()
            withTimeout(8_000) {
                input.transcriptions.filterNotNull().first { it.isFinal }.musicCommand()
            }
        } finally {
            ended.cancel()
        }
    } finally {
        failure.cancel()
    }
}
