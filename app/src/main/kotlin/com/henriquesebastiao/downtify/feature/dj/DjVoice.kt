package com.henriquesebastiao.downtify.feature.dj

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import kotlinx.coroutines.delay
import kotlin.math.sin

internal enum class VoicePhase { Idle, Starting, Listening, Finishing }

internal fun appendSpeech(draft: String, words: String): String {
    if (words.isBlank()) return draft
    val separator = if (draft.isEmpty() || draft.last().isWhitespace()) "" else " "
    return (draft + separator + words.trim()).take(600)
}

// A distinct listener for every tap prevents late callbacks from a previous
// recording from changing the next draft. Audio never goes to the DJ API.
internal class DjVoice(private val insert: (String) -> Unit) {
    var phase by mutableStateOf(VoicePhase.Idle)
        private set
    var partial by mutableStateOf("")
        private set
    var level by mutableFloatStateOf(0f)
        private set
    var error by mutableStateOf("")
    val active get() = phase != VoicePhase.Idle
    private var recognizer: SpeechRecognizer? = null
    private var session = 0

    fun start(context: Context) {
        if (active) return
        val listener = begin()
        try {
            val device = Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
            val service = when {
                device -> SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
                SpeechRecognizer.isRecognitionAvailable(context) -> SpeechRecognizer.createSpeechRecognizer(context)
                else -> return cancel("No speech service available. Enable voice typing in Android settings.")
            }
            recognizer = service
            service.setRecognitionListener(listener)
            service.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            })
        } catch (_: RuntimeException) {
            cancel("Couldn’t start voice typing. Check microphone access.")
        }
    }

    internal fun begin(): RecognitionListener {
        val id = ++session
        error = ""
        partial = ""
        level = 0f
        phase = VoicePhase.Starting
        return object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                if (id == session && phase == VoicePhase.Starting) phase = VoicePhase.Listening
            }
            override fun onBeginningOfSpeech() = onReadyForSpeech(null)
            override fun onRmsChanged(rmsdB: Float) {
                if (id == session && rmsdB.isFinite()) level = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
            }
            override fun onPartialResults(partialResults: Bundle?) {
                if (id == session) words(partialResults)?.let { partial = it }
            }
            override fun onEndOfSpeech() {
                if (id == session) phase = VoicePhase.Finishing
            }
            override fun onResults(results: Bundle?) {
                if (id == session) finish(words(results) ?: partial)
            }
            override fun onError(code: Int) {
                if (id != session) return
                if (partial.isNotBlank() && (phase == VoicePhase.Finishing || code == SpeechRecognizer.ERROR_NO_MATCH)) {
                    finish(partial)
                    return
                }
                cancel(when (code) {
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> microphoneDenied
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Didn’t catch that. Tap the mic to try again."
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Check your connection and try again."
                    SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
                        "Check your speech language in Android settings."
                    else -> "Voice typing unavailable. Tap the mic to retry."
                })
            }
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        }
    }

    private fun words(data: Bundle?) = data?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
        ?.firstOrNull { it.isNotBlank() }?.trim()

    fun stop() {
        if (!active || phase == VoicePhase.Finishing) return
        phase = VoicePhase.Finishing
        try {
            recognizer?.stopListening()
        } catch (_: RuntimeException) {
            finish(partial)
        }
    }

    fun finish(text: String) {
        if (!active) return
        cancel(if (text.isBlank()) "Didn’t catch that. Tap the mic to retry." else "")
        if (text.isNotBlank()) insert(text)
    }

    fun cancel(message: String = "") {
        session++
        phase = VoicePhase.Idle
        partial = ""
        level = 0f
        error = message
        val old = recognizer
        recognizer = null
        if (old != null) {
            runCatching { old.cancel() }
            runCatching { old.destroy() }
        }
    }
}

private const val microphoneDenied = "Allow microphone access in Android settings to use voice typing."

@Composable
internal fun rememberVoiceStart(voice: DjVoice, enabled: Boolean): () -> Unit {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var requested by remember(voice) { mutableStateOf(false) }
    var granted by remember(voice) { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (requested) {
            requested = false
            if (allowed) granted = true else voice.error = microphoneDenied
        }
    }
    DisposableEffect(voice, lifecycle, enabled) {
        fun resume() {
            if (enabled && granted && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                granted = false
                voice.start(context)
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> resume()
                Lifecycle.Event.ON_PAUSE -> if (voice.active) voice.cancel()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            requested = false
            granted = false
            voice.cancel()
            lifecycle.removeObserver(observer)
        }
    }
    LaunchedEffect(granted) {
        if (enabled && granted && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            granted = false
            voice.start(context)
        }
    }
    LaunchedEffect(voice, voice.phase) {
        when (voice.phase) {
            VoicePhase.Starting -> { delay(8000); voice.cancel("Voice typing couldn’t start. Try again.") }
            VoicePhase.Listening -> { delay(60000); voice.stop() }
            VoicePhase.Finishing -> { delay(4000); voice.finish(voice.partial) }
            VoicePhase.Idle -> Unit
        }
    }
    return {
        if (enabled && !requested && !voice.active && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                voice.start(context)
            } else {
                requested = true
                permission.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }
}

@Composable
internal fun VoiceBar(voice: DjVoice) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().height(56.dp).background(colors.surfaceContainerHigh, RoundedCornerShape(28.dp))
        .padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton({ voice.cancel() }) {
            Icon(painterResource(DowntifyIcons.Close), "Cancel voice typing")
        }
        Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
            val finishing = voice.phase == VoicePhase.Finishing
            Text(voice.partial.ifBlank { when (voice.phase) {
                VoicePhase.Starting -> "Starting…"
                VoicePhase.Finishing -> "Finishing…"
                else -> "Listening…"
            } }, style = MaterialTheme.typography.labelMedium, maxLines = 1,
                overflow = TextOverflow.Ellipsis, color = colors.onSurfaceVariant)
            val pulse = rememberInfiniteTransition(label = "Speech")
            val time by pulse.animateFloat(0f, 6.283185f,
                infiniteRepeatable(tween(1050, easing = LinearEasing)), label = "Wave")
            val level by animateFloatAsState(voice.level, tween(90), label = "Volume")
            Canvas(Modifier.fillMaxWidth().height(21.dp)) {
                val bars = (size.width / 5.dp.toPx()).toInt().coerceIn(8, 64)
                val step = size.width / bars
                repeat(bars) { i ->
                    val pulseHeight = .5f + .5f * sin(time + i * .69f) * sin(time * 2 + i * .17f)
                    val h = if (finishing) 0f else size.height * (.04f + pulseHeight * (.13f + level * .25f))
                    val x = (i + .5f) * step
                    drawLine(colors.primary, Offset(x, center.y - h), Offset(x, center.y + h), step * .56f, StrokeCap.Round)
                }
            }
        }
        FilledIconButton(onClick = voice::stop, modifier = Modifier.semantics { contentDescription = "Stop voice typing" }, enabled = voice.phase != VoicePhase.Finishing) {
            if (voice.phase == VoicePhase.Finishing) CircularProgressIndicator(Modifier.size(18.dp),
                strokeWidth = 2.dp)
            else Box(Modifier.size(16.dp).background(colors.onPrimary, RoundedCornerShape(4.dp)))
        }
    }
}
