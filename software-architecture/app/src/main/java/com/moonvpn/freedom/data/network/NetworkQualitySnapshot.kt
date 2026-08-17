package com.moonvpn.freedom.data.network

data class NetworkQualitySnapshot(
    val probe: NetworkProbeResult,
    val score: NetworkQualityScore,
    val measuredAt: Long =
        System.currentTimeMillis()
)