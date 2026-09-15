package com.moonvpn.freedom.data.network

import com.moonvpn.freedom.data.server.ServerConnectionInfo
import kotlinx.coroutines.delay

/** A separate repeat must agree; a lucky first batch must not decide KEEP. */
internal object OptimizationConfirmation {
    fun combine(before: NetworkBenchmarkResult, candidate: NetworkBenchmarkResult,
                confirmation: NetworkBenchmarkResult): NetworkBenchmarkResult =
        if (MeasuredGainPolicy.decide(before, confirmation) == OptimizationDecision.KEEP) {
            NetworkBenchmark().calculate(candidate.samples + confirmation.samples)
        } else confirmation

    suspend fun measure(runner: BenchmarkRunner, server: ServerConnectionInfo, rounds: Int,
                        before: NetworkBenchmarkResult, required: Boolean): NetworkBenchmarkResult {
        val candidate = runner.run(server, rounds)
        if (!required || MeasuredGainPolicy.decide(before, candidate) != OptimizationDecision.KEEP) return candidate
        delay(1500)
        return combine(before, candidate, runner.run(server, rounds))
    }
}
