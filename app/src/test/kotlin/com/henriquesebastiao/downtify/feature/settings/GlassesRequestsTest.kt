package com.henriquesebastiao.downtify.feature.settings

import com.meta.wearable.dat.speech.Speech
import com.meta.wearable.dat.speech.types.SpeechError
import com.meta.wearable.dat.speech.types.SpeechState
import com.meta.wearable.dat.speech.types.TranscriptionResult
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GlassesRequestsTest {
    private class Input : Speech {
        override val state = MutableStateFlow(SpeechState.STARTING)
        override val transcriptions = MutableStateFlow<TranscriptionResult?>(null)
        override val errors = MutableStateFlow<SpeechError?>(null)
        override val locale = MutableStateFlow<String?>("en_US")
        override val errorDetails = MutableStateFlow<String?>(null)
        override fun start(): Nothing = error("Already started")
        override fun stop() { state.value = SpeechState.STOPPED }
        fun assertClosed() {
            assertEquals(0, transcriptions.subscriptionCount.value)
            assertEquals(0, state.subscriptionCount.value)
            assertEquals(0, errors.subscriptionCount.value)
        }
    }

    @Test fun noPlaybackFromBackgroundConversationOrLowConfidenceResults() {
        assertNull(TranscriptionResult("I like this album", true, .99f).musicCommand())
        assertNull(TranscriptionResult("Play my playlist", false, 1f).musicCommand())
        assertNull(TranscriptionResult("Play something", true, .1f).musicCommand())
        assertNull(TranscriptionResult("play", true, 1f).musicCommand())
        assertEquals("Play my playlist Dawn", TranscriptionResult(" Play my playlist Dawn.", true, -1f).musicCommand())
    }

    @Test fun ignoresPartialResultsAndReleasesAllCollectorsAfterOneRequest() = runTest {
        val input = Input()
        var cues = 0
        val result = async { listenOnce(input) { cues++ } }
        runCurrent()
        assertEquals(0, cues)
        input.state.value = SpeechState.STARTED
        runCurrent()
        assertEquals(1, cues)
        input.transcriptions.value = TranscriptionResult("Play my", false, .9f)
        runCurrent()
        assertFalse(result.isCompleted)
        input.transcriptions.value = TranscriptionResult("Play my playlist Dawn", true, .95f)
        assertEquals("Play my playlist Dawn", result.await())
        input.assertClosed()
    }

    @Test fun timeoutAndCancelReleaseCollectors() = runTest {
        val input = Input().apply { state.value = SpeechState.STARTED }
        val result = async { listenOnce(input) {} }
        advanceTimeBy(7_999)
        assertFalse(result.isCompleted)
        advanceTimeBy(2)
        assertTrue(result.isCancelled)
        input.assertClosed()
        val second = launch { listenOnce(input) {} }
        runCurrent()
        second.cancelAndJoin()
        input.assertClosed()
    }

    @Test fun disconnectStopsListeningBeforeAnotherUtterance() = runTest {
        val input = Input().apply { state.value = SpeechState.STARTED }
        val result = async { runCatching { listenOnce(input) {} } }
        runCurrent()
        input.stop()
        assertTrue(result.await().isFailure)
        input.assertClosed()
    }
}
