package com.henriquesebastiao.downtify.core.data.offline

import org.junit.Assert.assertEquals
import org.junit.Test

class TransferMeterTest {
    @Test fun rollingSpeedAcrossTracksAndStalls() {
        val meter = TransferMeter(0)
        meter.record(2000000)
        assertEquals("2.00 MB/s", meter.sample(1000).speed)
        meter.trackId = "next"
        meter.record(1000000)
        assertEquals(OfflineTransfer("next", 1500000L), meter.sample(2000))
        assertEquals("Waiting for data", meter.sample(5000).speed)
        meter.record(60000)
        assertEquals("15.0 KB/s", meter.sample(6000).speed)
    }
}
