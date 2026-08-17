package com.moonvpn.freedom.data.network

data class TcpTuningExecutionResult(
    val applied: Boolean,
    val verified: Boolean,
    val rolledBack: Boolean,
    val message: String
)