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

        val download =
            isHigherBetter(
                before.downloadKbps,
                after.downloadKbps
            )

        val upload =
            isHigherBetter(
                before.uploadKbps,
                after.uploadKbps
            )

        val improvements =
            listOf(latency, jitter, loss, download, upload)
                .count { it }

        return BenchmarkComparison(
            latencyImproved = latency,
            jitterImproved = jitter,
            packetLossImproved = loss,
            overallImproved = improvements >= 3 ||
                (download && upload && improvements >= 2)
        )
    }

    private fun isLowerBetter(
        before: Double?,
        after: Double?
    ): Boolean {

        if (before == null || after == null) {
            return false
        }

        return after < before * IMPROVEMENT_TOLERANCE_LOWER
    }

    private fun isHigherBetter(
        before: Double?,
        after: Double?
    ): Boolean {

        if (before == null || after == null) {
            return false
        }

        return after > before * IMPROVEMENT_TOLERANCE_HIGHER
    }

    private companion object {
        const val IMPROVEMENT_TOLERANCE_LOWER = 0.97
        const val IMPROVEMENT_TOLERANCE_HIGHER = 1.03
    }
}
