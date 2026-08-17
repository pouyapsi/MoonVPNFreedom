package com.moonvpn.freedom.data.network

data class OptimizationWorkflowResult(
    val beforeBenchmark: NetworkBenchmarkResult,
    val tuning: TcpTuningWorkflowResult?,
    val afterBenchmark: NetworkBenchmarkResult?,
    val comparison: OptimizationComparison?,
    val decision: OptimizationDecision,
    val message: String
)