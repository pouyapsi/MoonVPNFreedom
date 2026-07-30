package com.moonvpn.freedom.data.network

class BenchmarkComparator {

    fun compare(
        before: OptimizationBenchmark,
        after: OptimizationBenchmark
    ): BenchmarkComparison {

        val latency =
            isLowerBetter(
                before.latencyMs,
                after.latencyMs
            )

        val jitter =
            isLowerBetter(
                before.jitterMs,
                after.jitterMs
            )

        val loss =
            isLowerBetter(
                before.packetLossPercent,
                after.packetLossPercent
            )

        val improvements =
            listOf(latency, jitter, loss)
                .count { it }

        return BenchmarkComparison(
            latencyImproved = latency,
            jitterImproved = jitter,
            packetLossImproved = loss,
            overallImproved = improvements >= 2
        )
    }

    private fun isLowerBetter(
        before: Double?,
        after: Double?
    ): Boolean {

        if (before == null || after == null) {
            return false
        }

        return after < before
    }
}