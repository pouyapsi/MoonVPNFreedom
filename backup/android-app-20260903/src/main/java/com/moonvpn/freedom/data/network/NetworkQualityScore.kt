package com.moonvpn.freedom.data.network

data class NetworkQualityScore(
    val score: Double,
    val latencyComponent: Double,
    val jitterComponent: Double,
    val packetLossComponent: Double
)