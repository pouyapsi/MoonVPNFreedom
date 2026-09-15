package com.moonvpn.freedom.data.network

import org.junit.Assert.*
import org.junit.Test

class OptimizationConfirmationTest {
    private fun data(down: Double) = NetworkBenchmark().calculate(
        List(5) { BenchmarkSample(150.0, 5.0, 0.0, down, 3000.0) })

    @Test fun unchangedConfirmationCancelsInitialGain() {
        val before = data(5000.0)
        val after = OptimizationConfirmation.combine(before, data(7000.0), data(5000.0))
        assertEquals(OptimizationDecision.INCONCLUSIVE, MeasuredGainPolicy.decide(before, after))
    }

    @Test fun regressionOnRepeatRollsBack() {
        val before = data(5000.0)
        val after = OptimizationConfirmation.combine(before, data(7000.0), data(3000.0))
        assertEquals(OptimizationDecision.ROLLBACK, MeasuredGainPolicy.decide(before, after))
    }

    @Test fun repeatedGainIncludesBothBatches() {
        val before = data(5000.0)
        val after = OptimizationConfirmation.combine(before, data(6500.0), data(6600.0))
        assertEquals(10, after.samples.size)
        assertEquals(OptimizationDecision.KEEP, MeasuredGainPolicy.decide(before, after))
    }
}
