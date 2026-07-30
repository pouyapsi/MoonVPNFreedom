package com.moonvpn.freedom.feature.connection

import com.moonvpn.freedom.data.network.SshConnectionState

data class RouteConnectionState(
    val direct: SshConnectionState? = null,
    val relay: SshConnectionState? = null
)