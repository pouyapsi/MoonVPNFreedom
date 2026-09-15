package com.moonvpn.freedom.data.network

data class OptimizationComparison(
    val before: NetworkBenchmarkResult,
    val after: NetworkBenchmarkResult,
    val latencyChangePercent: Double?,
    val jitterChangePercent: Double?,
    val packetLossChangePercent: Double?,
    val downloadChangePercent: Double?,
    val uploadChangePercent: Double?,
    val scoreChange: Double,
    val improved: Boolean
)
