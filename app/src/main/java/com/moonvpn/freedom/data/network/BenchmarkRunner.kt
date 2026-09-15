package com.moonvpn.freedom.data.network

import com.moonvpn.freedom.data.server.ServerConnectionInfo

class BenchmarkRunner(
    private val probe: NetworkQualityTester =
        NetworkQualityTester(),
    private val throughputProbe: SshThroughputProbe =
        SshThroughputProbe(),
    private val benchmark: NetworkBenchmark = NetworkBenchmark(),
    private val measurement: (suspend (ServerConnectionInfo, Int) -> NetworkBenchmarkResult)? = null
) {

    suspend fun run(
        server: ServerConnectionInfo,
        rounds: Int = 3
    ): NetworkBenchmarkResult {

        measurement?.let { return it(server, rounds) }

        val count = rounds.coerceIn(1, 10)

        val samples = buildList {
            repeat(count) {
                val result = probe.test(
                    host = server.host,
                    port = server.port
                )
                val throughput =
                    throughputProbe.sample(server)

                add(
                    BenchmarkSample(
                        latencyMs = result.averageLatencyMs,
                        jitterMs = result.jitterMs,
                        packetLossPercent =
                            result.packetLossPercent,
                        downloadKbps =
                            throughput.downloadKbps,
                        uploadKbps =
                            throughput.uploadKbps
                    )
                )
            }
        }

        return benchmark.calculate(samples)
    }
}
