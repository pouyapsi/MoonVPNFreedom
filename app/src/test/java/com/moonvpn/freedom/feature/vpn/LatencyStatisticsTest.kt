package com.moonvpn.freedom.feature.vpn

import org.junit.Assert.assertEquals
import org.junit.Test

class LatencyStatisticsTest {
    @Test fun medianDoesNotFavorOneLuckyProbe() {
        assertEquals(51.0, LatencyStatistics.median(listOf(10.0, 50.0, 51.0, 52.0, 500.0))!!, 0.0)
    }

    @Test fun robustJitterIgnoresOneLargeOutlier() {
        val jitter = LatencyStatistics.robustJitter(listOf(50.0, 51.0, 52.0, 53.0, 500.0))!!
        assertEquals(1.4826, jitter, 0.0001)
    }
}
