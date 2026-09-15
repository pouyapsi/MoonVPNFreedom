package com.moonvpn.freedom.data.network

import org.junit.Assert.assertEquals
import org.junit.Test

class MeasuredGainPolicyTest {
    private fun result(down: List<Double> = List(5) { 5000.0 }, up: Double = 3000.0,
                       latency: Double = 150.0, score: Double = 50.0): NetworkBenchmarkResult =
        NetworkBenchmarkResult(down.map { BenchmarkSample(latency, 5.0, 0.0, it, up) },
            latency, 5.0, 0.0, down.average(), up, score)

    @Test fun scoreOnlyGainIsNotAnImprovement() {
        assertEquals(OptimizationDecision.INCONCLUSIVE,
            MeasuredGainPolicy.decide(result(), result(score = 80.0)))
    }

    @Test fun actualDownloadGainDoesNotDependOnClippedScore() {
        assertEquals(OptimizationDecision.KEEP,
            MeasuredGainPolicy.decide(result(score = 0.0), result(List(5) { 6500.0 }, score = 0.0)))
    }

    @Test fun meaningfulLatencyGainAbove100msIsRecognized() {
        assertEquals(OptimizationDecision.KEEP, MeasuredGainPolicy.decide(result(), result(latency = 110.0)))
    }

    @Test fun downloadGainCannotHideWorseDelay() {
        assertEquals(OptimizationDecision.ROLLBACK,
            MeasuredGainPolicy.decide(result(), result(List(5) { 6500.0 }, latency = 200.0)))
    }

    @Test fun oneLuckyTransferDoesNotCount() {
        assertEquals(OptimizationDecision.INCONCLUSIVE,
            MeasuredGainPolicy.decide(result(), result(listOf(5000.0, 5000.0, 5000.0, 5000.0, 8000.0))))
    }

    @Test fun fivePercentOrTinyAbsoluteGainIsNotEnough() {
        assertEquals(OptimizationDecision.INCONCLUSIVE,
            MeasuredGainPolicy.decide(result(), result(List(5) { 5250.0 })))
        assertEquals(OptimizationDecision.INCONCLUSIVE,
            MeasuredGainPolicy.decide(result(List(5) { 35.0 }), result(List(5) { 75.0 })))
    }

    @Test fun uploadRegressionIsRolledBackEvenWithFastDownload() {
        assertEquals(OptimizationDecision.ROLLBACK,
            MeasuredGainPolicy.decide(result(), result(List(5) { 6500.0 }, up = 2500.0)))
    }

    @Test fun evenSampleMedianUsesBothMiddleValues() {
        assertEquals(5.0, MeasuredGainPolicy.median(listOf(1.0, 4.0, 6.0, 10.0))!!, 0.0)
    }
}
