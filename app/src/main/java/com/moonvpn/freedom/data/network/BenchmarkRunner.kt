package com.moonvpn.freedom.data.network

import com.moonvpn.freedom.data.server.ServerConnectionInfo

class BenchmarkRunner(
    private val probe: NetworkQualityTester =
        NetworkQualityTester(),
    private val benchmark: NetworkBenchmark =
        NetworkBenchmark()
) {

    fun run(
        server: ServerConnectionInfo,
        rounds: Int = 3
    ): NetworkBenchmarkResult {

        val count = rounds.coerceIn(1, 10)

        val samples = buildList {
            repeat(count) {
                val result = probe.test(
                    host = server.host,
                    port = server.port
                )

                add(
                    BenchmarkSample(
                        latencyMs = result.averageLatencyMs,
                        jitterMs = result.jitterMs,
                        packetLossPercent =
                            result.packetLossPercent
                    )
                )
            }
        }

        return benchmark.calculate(samples)
    }
}