package com.moonvpn.freedom.data.network

data class TcpTuningChangeResult(
    val success: Boolean,
    val message: String,
    val rollbackAvailable: Boolean
)