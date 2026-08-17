package com.moonvpn.freedom.data.connection

data class ConnectionCheckState(
    val checking: Boolean = false,
    val result: ConnectionCheckResult? = null,
    val error: String? = null
)