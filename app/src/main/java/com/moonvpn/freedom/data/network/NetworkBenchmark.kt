package com.moonvpn.freedom.data.network

import kotlin.math.min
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
                averageDownloadKbps = null,
                averageUploadKbps = null,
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

        val download =
            average(samples.map { it.downloadKbps })

        val upload =
            average(samples.map { it.uploadKbps })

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

        val downloadScore =
            download?.let { min(100.0, it / 1_000.0) }
                ?: 0.0

        val uploadScore =
            upload?.let { min(100.0, it / 1_000.0) }
                ?: 0.0

        val throughputScore =
            downloadScore * 0.6 + uploadScore * 0.4

        val hasThroughput =
            download != null || upload != null

        val score =
            if (hasThroughput) {
                latencyScore * 0.35 +
                    jitterScore * 0.20 +
                    lossScore * 0.15 +
                    throughputScore * 0.30
            } else {
                latencyScore * 0.50 +
                    jitterScore * 0.30 +
                    lossScore * 0.20
            }

        return NetworkBenchmarkResult(
            samples = samples,
            averageLatencyMs = latency,
            averageJitterMs = jitter,
            averagePacketLossPercent = loss,
            averageDownloadKbps = download,
            averageUploadKbps = upload,
            score = score
        )
    }
}
