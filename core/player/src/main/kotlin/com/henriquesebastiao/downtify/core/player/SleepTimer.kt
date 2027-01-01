package com.henriquesebastiao.downtify.core.player

import android.os.SystemClock
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest

/** The playback service owns the countdown even when the activity is gone. */
@Singleton
class SleepTimer @Inject constructor() {
    private val deadline = MutableStateFlow<Long?>(null)
    private val seconds = MutableStateFlow(0)
    val remaining = seconds.asStateFlow()

    fun set(minutes: Int) {
        require(minutes in 0..1440)
        seconds.value = minutes * 60
        deadline.value = if (minutes == 0) null else SystemClock.elapsedRealtime() + minutes * 60_000L
    }

    internal suspend fun run(pause: () -> Unit) {
        deadline.collectLatest { end ->
            if (end == null) return@collectLatest
            while (deadline.value == end) {
                val left = end - SystemClock.elapsedRealtime()
                if (left <= 0) {
                    set(0)
                    pause()
                    break
                }
                seconds.value = ((left + 999) / 1000).toInt()
                delay(minOf(left, 1000L))
            }
        }
    }
}
