package com.moonvpn.freedom.data.connection

data class ConnectionCheckResult(
    val reachable: Boolean,
    val latencyMs: Long? = null,
    val message: String = ""
)