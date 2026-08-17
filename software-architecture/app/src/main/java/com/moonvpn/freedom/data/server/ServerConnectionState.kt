package com.moonvpn.freedom.data.server

data class ServerConnectionState(
    val server: ServerConnectionInfo? = null,
    val relay: ServerConnectionInfo? = null,
    val isConfigured: Boolean = false
)