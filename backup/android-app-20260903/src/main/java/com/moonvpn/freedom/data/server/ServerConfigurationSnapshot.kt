package com.moonvpn.freedom.data.server

data class ServerConfigurationSnapshot(
    val mainServer: ServerConnectionInfo?,
    val relayServer: ServerConnectionInfo?
) {
    val isComplete: Boolean
        get() =
            mainServer != null &&
                relayServer != null
}