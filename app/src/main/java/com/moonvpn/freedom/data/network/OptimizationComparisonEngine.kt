package com.moonvpn.freedom.data.network

class OptimizationComparisonEngine {

    fun compare(
        before: NetworkBenchmarkResult,
        after: NetworkBenchmarkResult
    ): OptimizationComparison {

        fun percentageChange(
            old: Double?,
            new: Double?
        ): Double? {

            if (old == null || new == null) {
                return null
            }

            if (old == 0.0) {
                return null
            }

            return ((new - old) / old) * 100.0
        }

        val latencyChange =
            percentageChange(
                before.averageLatencyMs,
                after.averageLatencyMs
            )

        val jitterChange =
            percentageChange(
                before.averageJitterMs,
                after.averageJitterMs
            )

        val lossChange =
            percentageChange(
                before.averagePacketLossPercent,
                after.averagePacketLossPercent
            )

        val downloadChange =
            percentageChange(
                before.averageDownloadKbps,
                after.averageDownloadKbps
            )

        val uploadChange =
            percentageChange(
                before.averageUploadKbps,
                after.averageUploadKbps
            )

        val scoreChange =
            after.score - before.score

        return OptimizationComparison(
            before = before,
            after = after,
            latencyChangePercent = latencyChange,
            jitterChangePercent = jitterChange,
            packetLossChangePercent = lossChange,
            downloadChangePercent = downloadChange,
            uploadChangePercent = uploadChange,
            scoreChange = scoreChange,
            improved = scoreChange > 0.0
        )
    }
}
