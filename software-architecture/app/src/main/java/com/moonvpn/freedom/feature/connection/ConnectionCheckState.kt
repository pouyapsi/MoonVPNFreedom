package com.moonvpn.freedom.feature.connection

import com.moonvpn.freedom.data.server.ServerConnectionInfo

data class ConnectionCheckState(
    val mainServer: ServerConnectionInfo? = null,
    val relayServer: ServerConnectionInfo? = null,
    val status: ConnectionCheckStatus =
        ConnectionCheckStatus.IDLE,
    val message: String? = null
)