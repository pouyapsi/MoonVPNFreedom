package com.moonvpn.freedom.feature.pathoptimizer

import com.moonvpn.freedom.feature.pathoptimizer.model.ProbeStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProbeStatsTest {
    @Test
    fun packetLossIsWeightedMoreThanSmallLatencyDifference() {
        val stable = ProbeStats.fromSamples(listOf(80, 82, 81, 83))
        val lossy = ProbeStats.fromSamples(listOf(55, null, 57, null))
        assertTrue(stable.score < lossy.score)
    }

    @Test
    fun relayCombinationAddsBothLegs() {
        val first = ProbeStats.fromSamples(listOf(20, 21, 22, 20))
        val second = ProbeStats.fromSamples(listOf(40, 42, 41, 40))
        val combined = ProbeStats.combine(first, second)
        assertTrue(combined.reachable)
        assertEquals(61.0, combined.medianMs ?: 0.0, 2.0)
    }

    @Test
    fun unreachableSamplesProduceInfiniteScore() {
        val result = ProbeStats.fromSamples(listOf(null, null, null))
        assertTrue(result.score.isInfinite())
        assertEquals(100.0, result.lossPercent, 0.0)
    }
}
