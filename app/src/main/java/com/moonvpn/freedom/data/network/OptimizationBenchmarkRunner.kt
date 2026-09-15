package com.moonvpn.freedom.data.network

import com.moonvpn.freedom.data.server.ServerConnectionInfo

class OptimizationBenchmarkRunner(
    private val runner: BenchmarkRunner =
        BenchmarkRunner(),
    private val comparisonEngine:
        OptimizationComparisonEngine =
        OptimizationComparisonEngine()
) {

    suspend fun compare(
        server: ServerConnectionInfo,
        before: NetworkBenchmarkResult,
        rounds: Int = 3
    ): OptimizationBenchmarkResult {

        val after =
            runner.run(
                server = server,
                rounds = rounds
            )

        val comparison =
            comparisonEngine.compare(
                before = before,
                after = after
            )

        return OptimizationBenchmarkResult(
            before = before,
            after = after,
            comparison = comparison
        )
    }
}
