package com.moonvpn.freedom.data.network

data class RouteQualityResult(
    val route: NetworkRoute,
    val reachable: Boolean,
    val clientToRelay: NetworkQualityTestResult? = null,
    val relayToServer: NetworkQualityTestResult? = null,
    val directToServer: NetworkQualityTestResult? = null,
    val totalLatencyMs: Double? = null,
    val totalJitterMs: Double? = null,
    val totalPacketLossPercent: Double? = null,
    val score: Double = 0.0,
    val error: String? = null
)