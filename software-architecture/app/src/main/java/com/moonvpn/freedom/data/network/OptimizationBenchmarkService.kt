package com.moonvpn.freedom.data.network

import com.moonvpn.freedom.data.server.ServerConnectionInfo

class OptimizationBenchmarkService(
    private val tester: NetworkQualityTester =
        NetworkQualityTester()
) {

    suspend fun measure(
        server: ServerConnectionInfo
    ): OptimizationBenchmark {

        val result = tester.test(
            host = server.host,
            port = server.port
        )

        return OptimizationBenchmark(
            latencyMs = result.averageLatencyMs,
            jitterMs = result.jitterMs,
            packetLossPercent = result.packetLossPercent
        )
    }
}