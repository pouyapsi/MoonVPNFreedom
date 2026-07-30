package com.moonvpn.freedom.data.network

data class TcpOptimizationState(
    val running: Boolean = false,
    val message: String = "",
    val result: TcpTuningExecutionResult? = null,
    val error: String? = null
)