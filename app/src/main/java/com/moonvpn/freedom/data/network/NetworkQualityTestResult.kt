package com.moonvpn.freedom.data.network

data class NetworkQualityTestResult(
    val probe: NetworkProbeResult,
    val score: NetworkQualityScore
) {
    val reachable: Boolean
        get() = probe.reachable

    val averageLatencyMs: Double?
        get() = probe.latencyMs

    val jitterMs: Double?
        get() = probe.jitterMs

    val packetLossPercent: Double?
        get() = probe.packetLossPercent
}
