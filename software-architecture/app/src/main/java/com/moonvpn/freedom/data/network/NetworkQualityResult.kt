package com.moonvpn.freedom.data.network

data class NetworkQualityResult(
    val reachable: Boolean,
    val averageLatencyMs: Double? = null,
    val jitterMs: Double? = null,
    val packetLossPercent: Double = 100.0,
    val samples: Int = 0,
    val message: String = ""
)