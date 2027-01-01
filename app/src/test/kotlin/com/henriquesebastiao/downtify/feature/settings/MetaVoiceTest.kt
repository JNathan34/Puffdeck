package com.henriquesebastiao.downtify.feature.settings

import com.meta.wearable.dat.core.voiceinvocations.VoiceInvocationsStream
import com.meta.wearable.dat.core.voiceinvocations.types.SessionState
import com.meta.wearable.dat.core.voiceinvocations.types.VoiceInvocationError
import com.meta.wearable.dat.core.voiceinvocations.types.actions.LaunchApp
import com.meta.wearable.dat.core.voiceinvocations.types.actions.ResponseHandle
import com.meta.wearable.dat.core.voiceinvocations.types.actions.VoiceInvocation
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MetaVoiceTest {
    private class Stream : VoiceInvocationsStream {
        override val invocations = MutableSharedFlow<VoiceInvocation>()
        override val state = MutableStateFlow(SessionState.STARTED)
        override val errors = MutableSharedFlow<VoiceInvocationError>()
        var closes = 0
        override fun close() { closes++ }
    }

    private class Reply : ResponseHandle {
        val answers = mutableListOf<Boolean>()
        override suspend fun sendSuccess(actionOutput: String?) = answers.add(true)
        override suspend fun sendFailure(actionOutput: String?) = answers.add(false)
    }

    @Test fun warmIntentsReuseOneStreamAndOnlySdkActionsInvokeLaunch() = runTest {
        val streams = mutableListOf<Stream>()
        val window = VoiceWindow(this) { Stream().also { streams.add(it) } }
        var calls = 0
        val onLaunch: suspend () -> Boolean = {
            calls++
            true
        }
        window.listen(onLaunch)
        advanceTimeBy(14_000)
        window.listen(onLaunch)
        advanceTimeBy(2_000)
        val stream = streams.single()
        assertEquals(1, stream.invocations.subscriptionCount.value)
        assertEquals(0, calls)
        val first = Reply()
        val second = Reply()
        stream.invocations.emit(LaunchApp(first))
        stream.invocations.emit(LaunchApp(second))
        stream.invocations.emit(LaunchApp(first))
        advanceUntilIdle()
        assertEquals(2, calls)
        assertEquals(listOf(true), first.answers)
        assertEquals(listOf(true), second.answers)
        assertEquals(1, stream.closes)
        assertEquals(0, stream.invocations.subscriptionCount.value)
        window.listen(onLaunch)
        advanceUntilIdle()
        assertEquals(2, streams.size)
        assertEquals(1, streams.last().closes)
        assertEquals(2, calls)
    }

    @Test fun rejectedFailedAndStalledLaunchEachGetOneFailure() = runTest {
        val stream = Stream()
        val window = VoiceWindow(this) { stream }
        val replies = List(3) { Reply() }
        var calls = 0
        window.listen {
            when (++calls) {
                1 -> false
                2 -> error("Launch unavailable")
                else -> awaitCancellation()
            }
        }
        runCurrent()
        replies.forEach { stream.invocations.emit(LaunchApp(it)) }
        advanceUntilIdle()
        assertEquals(3, calls)
        replies.forEach { assertEquals(listOf(false), it.answers) }
        assertEquals(1, stream.closes)
    }
}
