package com.henriquesebastiao.downtify.core.data.offline

import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

data class OfflineTransfer(val trackId: String, val bytesPerSecond: Long) {
    val speed: String get() = when {
        bytesPerSecond <= 0L -> "Waiting for data"
        bytesPerSecond < 1000 -> "$bytesPerSecond B/s"
        bytesPerSecond < 100000 -> String.format(Locale.ROOT, "%.1f KB/s", bytesPerSecond / 1000.0)
        else -> String.format(Locale.ROOT, "%.2f MB/s", bytesPerSecond / 1000000.0)
    }
}

/** Sample the whole queue so brief gaps between tracks don't reset the speed. */
internal class TransferMeter(startMs: Long) {
    @Volatile var trackId = ""
    private val bytes = AtomicLong()
    private val samples = ArrayDeque<Pair<Long, Long>>().apply { add(startMs to 0L) }

    fun record(count: Int) {
        bytes.addAndGet(count.toLong())
    }

    fun sample(nowMs: Long): OfflineTransfer {
        val current = bytes.get()
        samples.addLast(nowMs to current)
        while (samples.size > 2 && nowMs - samples[1].first >= 3000) samples.removeFirst()
        val (start, previous) = samples.first()
        return OfflineTransfer(trackId, (current - previous) * 1000 / (nowMs - start).coerceAtLeast(1))
    }
}
