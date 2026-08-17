package com.moonvpn.freedom.data.network

import kotlin.math.max

class NetworkBenchmark {

    fun calculate(
        samples: List<BenchmarkSample>
    ): NetworkBenchmarkResult {

        if (samples.isEmpty()) {
            return NetworkBenchmarkResult(
                samples = emptyList(),
                averageLatencyMs = null,
                averageJitterMs = null,
                averagePacketLossPercent = null,
                score = 0.0
            )
        }

        fun average(
            values: List<Double?>
        ): Double? {
            val valid =
                values.filterNotNull()

            return if (valid.isEmpty()) {
                null
            } else {
                valid.average()
            }
        }

        val latency =
            average(samples.map { it.latencyMs })

        val jitter =
            average(samples.map { it.jitterMs })

        val loss =
            average(samples.map { it.packetLossPercent })

        val latencyScore =
            latency?.let {
                max(
                    0.0,
                    100.0 - it
                )
            } ?: 0.0

        val jitterScore =
            jitter?.let {
                max(
                    0.0,
                    100.0 - (it * 2.0)
                )
            } ?: 0.0

        val lossScore =
            loss?.let {
                max(
                    0.0,
                    100.0 - (it * 2.0)
                )
            } ?: 0.0

        val score =
            (
                latencyScore * 0.5 +
                jitterScore * 0.3 +
                lossScore * 0.2
            )

        return NetworkBenchmarkResult(
            samples = samples,
            averageLatencyMs = latency,
            averageJitterMs = jitter,
            averagePacketLossPercent = loss,
            score = score
        )
    }
}