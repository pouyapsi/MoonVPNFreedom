package com.moonvpn.freedom.feature.relay

import com.moonvpn.freedom.data.server.ServerConnectionInfo

data class RelayState(
    val relay: ServerConnectionInfo? = null,
    val saved: Boolean = false
)