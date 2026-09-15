package com.moonvpn.freedom.data.network

data class NetworkProbeResult(
    val host: String,
    val port: Int,
    val reachable: Boolean,
    val latencyMs: Double?,
    val jitterMs: Double?,
    val packetLossPercent: Double?,
    val samples: Int,
    val error: String? = null
)