package com.moonvpn.freedom.data.network

data class NetworkCapabilities(
    val tcpCongestionControl: String? = null,
    val availableCongestionControls: List<String> = emptyList(),
    val supportsBbr: Boolean = false,
    val supportsBbrV2: Boolean = false
)