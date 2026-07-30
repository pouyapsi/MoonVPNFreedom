package com.moonvpn.freedom.feature.connection

import com.moonvpn.freedom.data.server.ServerConnectionInfo

data class ConnectionTarget(
    val route: ConnectionRoute,
    val mainServer: ServerConnectionInfo,
    val relayServer: ServerConnectionInfo?
)