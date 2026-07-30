package com.moonvpn.freedom.feature.server

import com.moonvpn.freedom.data.server.ServerConnectionInfo

data class ServerSetupState(
    val server: ServerConnectionInfo? = null,
    val saved: Boolean = false,
    val error: String? = null
)