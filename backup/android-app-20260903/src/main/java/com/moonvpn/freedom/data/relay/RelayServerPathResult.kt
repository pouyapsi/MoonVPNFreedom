package com.moonvpn.freedom.data.relay

data class RelayServerPathResult(
    val reachable: Boolean,
    val latencyMs: Double? = null,
    val message: String = ""
)