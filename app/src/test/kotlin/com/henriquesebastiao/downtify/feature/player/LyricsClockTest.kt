package com.henriquesebastiao.downtify.feature.player

import com.henriquesebastiao.downtify.core.network.dto.LyricsDto
import com.henriquesebastiao.downtify.core.player.PlayerState
import org.junit.Assert.assertEquals
import org.junit.Test

class LyricsClockTest {
    private val sample = PlayerState(isPlaying = true, positionMs = 5_000L, sampledAtMs = 10_000L)

    @Test fun jitterNeverReversesOrFreezesTheGlow() {
        for (speed in listOf(.5f, 1f, 1.5f)) {
            val motion = LyricMotion()
            var previous = motion.frame(0, 5000, speed)
            for (i in 1..300) {
                val noise = if (i / 60 % 2 == 0) -85 else 85
                val now = motion.frame(i * 8_333_333L, 5000 + (i * speed * 1000 / 120).toLong() + noise, speed)
                org.junit.Assert.assertTrue(now - previous in 3L..16L)
                previous = now
            }
        }
    }

    @Test fun seeksAndResumesSnapToPlayback() {
        val motion = LyricMotion()
        motion.frame(0, 8000, 1f)
        assertEquals(2300L, motion.frame(16_000_000, 2300, 1f))
        assertEquals(9100L, motion.frame(32_000_000, 9100, 1f))
        motion.reset()
        assertEquals(9010L, motion.frame(48_000_000, 9010, 1f))
    }

    @Test fun openingBetweenTicksUsesThePlayerSampleTime() {
        assertEquals(5_430L, sample.lyricPosition(10_430))
        assertEquals(5_645L, sample.copy(speed = 1.5f).lyricPosition(10_430))
        assertEquals(5_750L, sample.lyricPosition(19_000))
        assertEquals(5_090L, sample.copy(durationMs = 5_090).lyricPosition(10_430))
    }

    @Test fun pauseBufferSeekAndNextTrackResetTheClock() {
        assertEquals(5_000L, sample.copy(isPlaying = false).lyricPosition(10_430))
        assertEquals(5_000L, sample.copy(isBuffering = true).lyricPosition(10_430))
        assertEquals(2_020L, sample.copy(positionMs = 2_000, sampledAtMs = 10_410).lyricPosition(10_430))
        assertEquals(0L, sample.copy(positionMs = 0, sampledAtMs = 10_430).lyricPosition(10_430))
    }

    @Test fun correctedLyricsDoNotReapplyTheOriginalManualShift() {
        val original = LyricsDto(synced = "[00:01.000]Cue")
        val corrected = original.copy(synced = "[00:05.800]Cue", autoTimed = true)
        assertEquals("song", LyricsState.Loaded("song", original.toModel()).timingKey)
        assertEquals("aligned:song", LyricsState.Loaded("song", corrected.toModel()).timingKey)
        assertEquals(5800L, corrected.toModel().synced.single().timeMs)
    }
}
