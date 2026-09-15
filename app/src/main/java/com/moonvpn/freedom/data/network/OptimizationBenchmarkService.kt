package com.moonvpn.freedom.data.network

import com.moonvpn.freedom.data.server.ServerConnectionInfo

class OptimizationBenchmarkService(
    private val tester: NetworkQualityTester =
        NetworkQualityTester(),
    private val throughputProbe: SshThroughputProbe =
        SshThroughputProbe()
) {

    suspend fun measure(
        server: ServerConnectionInfo,
        rounds: Int = 3
    ): OptimizationBenchmark {

        val count = rounds.coerceIn(3, 10)
        val samples = buildList {
            repeat(count) {
                val result = tester.test(
                    host = server.host,
                    port = server.port
                )
                val throughput = throughputProbe.sample(server)
                add(
                    OptimizationBenchmark(
                        latencyMs = result.averageLatencyMs,
                        jitterMs = result.jitterMs,
                        packetLossPercent = result.packetLossPercent,
                        downloadKbps = throughput.downloadKbps,
                        uploadKbps = throughput.uploadKbps
                    )
                )
            }
        }

        return OptimizationBenchmark(
            latencyMs = average(samples.map { it.latencyMs }),
            jitterMs = average(samples.map { it.jitterMs }),
            packetLossPercent = average(samples.map { it.packetLossPercent }),
            downloadKbps = average(samples.map { it.downloadKbps }),
            uploadKbps = average(samples.map { it.uploadKbps })
        )
    }

    private fun average(values: List<Double?>): Double? =
        values.filterNotNull().takeIf { it.isNotEmpty() }?.average()
}
