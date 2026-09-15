package com.moonvpn.freedom.data.network

import org.junit.Assert.assertEquals
import org.junit.Test

class BenchmarkEvidencePolicyTest {
    private fun result(down: List<Double?>, up: Double = 5000.0, score: Double = 50.0) =
        NetworkBenchmarkResult(down.map { BenchmarkSample(80.0, 5.0, 0.0, it, up) },
            80.0, 5.0, 0.0, down.filterNotNull().average(), up, score)

    private fun decide(before: NetworkBenchmarkResult, after: NetworkBenchmarkResult) =
        OptimizationDecisionEngine().decide(OptimizationComparisonEngine().compare(before, after))

    @Test fun stableImprovementIsKept() {
        assertEquals(OptimizationDecision.KEEP,
            decide(result(List(5) { 5000.0 }), result(List(5) { 6500.0 }, score = 60.0)))
    }

    @Test fun aggregateScoreCannotHideSlowerUpload() {
        assertEquals(OptimizationDecision.ROLLBACK,
            decide(result(List(5) { 5000.0 }), result(List(5) { 6500.0 }, up = 2000.0, score = 70.0)))
    }

    @Test fun unstableMobileMeasurementsAreNotProofOfImprovement() {
        assertEquals(OptimizationDecision.INCONCLUSIVE,
            decide(result(List(5) { 5000.0 }), result(listOf(500.0, 2000.0, 9000.0, 500.0, 8000.0), score = 70.0)))
    }

    @Test fun failedAndNonFiniteTransfersAreInconclusive() {
        for (invalid in listOf(null, Double.NaN, Double.POSITIVE_INFINITY)) {
            assertEquals(OptimizationDecision.INCONCLUSIVE,
                decide(result(List(5) { 5000.0 }), result(listOf(6000.0, 6000.0, invalid, 6000.0, 6000.0))))
        }
    }
}
