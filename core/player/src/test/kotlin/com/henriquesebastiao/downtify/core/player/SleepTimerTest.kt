package com.henriquesebastiao.downtify.core.player

import android.os.SystemClock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SleepTimerTest {
    @Test
    fun replacingAndCancellingDoNotLeaveOldPausesBehind() = runTest {
        val timer = SleepTimer()
        var pauses = 0
        backgroundScope.launch { timer.run { pauses++ } }
        fun tick(seconds: Int) {
            SystemClock.sleep(seconds * 1000L)
            advanceTimeBy(1000)
            runCurrent()
        }
        timer.set(10)
        runCurrent()
        tick(300)
        assertEquals(300, timer.remaining.value)
        timer.set(60)
        runCurrent()
        tick(301)
        assertEquals(3299, timer.remaining.value)
        timer.set(0)
        runCurrent()
        tick(3600)
        assertEquals(0, pauses)
        timer.set(7)
        runCurrent()
        tick(420)
        tick(1)
        assertEquals(1, pauses)
        assertEquals(0, timer.remaining.value)
    }
}
