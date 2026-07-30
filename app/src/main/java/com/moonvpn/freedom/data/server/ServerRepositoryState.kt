package com.moonvpn.freedom.data.server

data class ServerRepositoryState(
    val mainServer: ServerConnectionInfo? = null,
    val relayServer: ServerConnectionInfo? = null
) {
    val hasMainServer: Boolean
        get() = mainServer != null

    val hasRelayServer: Boolean
        get() = relayServer != null
}