package com.moonvpn.freedom.data.network

data class NetworkQualityTestResult(
    val probe: NetworkProbeResult,
    val score: NetworkQualityScore
) {
    val averageLatencyMs: Double?
        get() = probe.latencyMs

    val jitterMs: Double?
        get() = probe.jitterMs

    val packetLossPercent: Double?
        get() = probe.packetLossPercent
}