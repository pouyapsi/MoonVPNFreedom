package com.moonvpn.freedom.data.network

data class RouteSelectionResult(
    val selectedRoute: NetworkRoute,
    val direct: RouteQualityResult?,
    val relay: RouteQualityResult?,
    val reason: String
)