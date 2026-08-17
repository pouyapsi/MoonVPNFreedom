package com.moonvpn.freedom.data.network

data class TcpTuningApplyResult(
    val success: Boolean,
    val message: String,
    val previousCongestionControl: String? = null,
    val previousQdisc: String? = null
)