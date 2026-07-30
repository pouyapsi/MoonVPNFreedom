package com.moonvpn.freedom.data.network

data class NetworkQualityState(
    val running: Boolean = false,
    val result: NetworkQualityTestResult? = null,
    val error: String? = null
)