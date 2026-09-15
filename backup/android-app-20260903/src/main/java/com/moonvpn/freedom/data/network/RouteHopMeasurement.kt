package com.moonvpn.freedom.data.network

data class RouteHopMeasurement(
    val source: String,
    val destination: String,
    val result: NetworkProbeResult
)