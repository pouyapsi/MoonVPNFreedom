package com.moonvpn.freedom.data.network

data class OptimizationBenchmarkResult(
    val before: NetworkBenchmarkResult,
    val after: NetworkBenchmarkResult,
    val comparison: OptimizationComparison
)