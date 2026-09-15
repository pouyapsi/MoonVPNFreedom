package com.moonvpn.freedom.data.network

data class NetworkInspectionResult(
    val success: Boolean,
    val capabilities: NetworkCapabilities? = null,
    val message: String = ""
)