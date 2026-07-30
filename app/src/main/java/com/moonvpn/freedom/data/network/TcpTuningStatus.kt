package com.moonvpn.freedom.data.network

data class TcpTuningStatus(
    val congestionControl: String? = null,
    val availableAlgorithms: List<String> = emptyList(),
    val defaultQdisc: String? = null,
    val recommendedCongestionControl: String? = null,
    val recommendedQdisc: String? = null
)