package com.moonvpn.freedom.data.server

data class RelayConnectionInfo(
    val host: String,
    val port: Int = 22,
    val username: String,
    val password: String
)