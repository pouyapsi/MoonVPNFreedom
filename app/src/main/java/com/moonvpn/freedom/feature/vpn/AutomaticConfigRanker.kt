package com.moonvpn.freedom.feature.vpn

object AutomaticConfigRanker {
    fun rank(results: List<AutomaticConfigResult>): List<AutomaticConfigResult> {
        val successful = results.filter { it.benchmark != null }
        if (successful.isEmpty()) return results
        val down = successful.mapNotNull { it.benchmark?.averageDownloadKbps }
        val up = successful.mapNotNull { it.benchmark?.averageUploadKbps }
        val latency = successful.mapNotNull { it.benchmark?.averageLatencyMs }
        val jitter = successful.mapNotNull { it.benchmark?.averageJitterMs }
        val loss = successful.mapNotNull { it.benchmark?.averagePacketLossPercent }
        return results.map { result ->
            val benchmark = result.benchmark ?: return@map result
            val score = 100.0 * (
                0.30 * normalize(benchmark.averageDownloadKbps, down, false) +
                    0.10 * normalize(benchmark.averageUploadKbps, up, false) +
                    0.30 * normalize(benchmark.averageLatencyMs, latency, true) +
                    0.15 * normalize(benchmark.averageJitterMs, jitter, true) +
                    0.10 * normalize(benchmark.averagePacketLossPercent, loss, true) +
                    0.05 * normalize(result.latencyEvidence.jitterMs,
                        successful.mapNotNull { it.latencyEvidence.jitterMs }, true)
                )
            result.copy(score = score)
        }.sortedWith(compareByDescending<AutomaticConfigResult> {
            VpnPathStabilityPolicy.isStable(it.benchmark)
        }.thenByDescending { it.score ?: -1.0 }
            .thenByDescending { it.latencyEvidence.successfulRuns }
            .thenBy { it.latencyEvidence.medianDelayMs ?: Double.MAX_VALUE })
    }

    private fun normalize(value: Double?, values: List<Double>, lowerIsBetter: Boolean): Double {
        if (value == null || values.isEmpty()) return 0.0
        val min = values.min()
        val max = values.max()
        if (max - min < 0.0001) return 0.5
        val normalized = (value - min) / (max - min)
        return if (lowerIsBetter) 1.0 - normalized else normalized
    }
}
