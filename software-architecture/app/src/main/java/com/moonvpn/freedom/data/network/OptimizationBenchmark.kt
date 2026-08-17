package com.moonvpn.freedom.data.network

data class OptimizationBenchmark(
    val latencyMs: Double?,
    val jitterMs: Double?,
    val packetLossPercent: Double?
)