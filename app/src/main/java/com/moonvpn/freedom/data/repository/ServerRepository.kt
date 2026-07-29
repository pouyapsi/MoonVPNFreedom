package com.moonvpn.freedom.data.repository

import com.moonvpn.freedom.data.model.ServerInfo

object ServerRepository {

    private var serverInfo: ServerInfo? = null

    fun saveServer(info: ServerInfo) {
        serverInfo = info
    }

    fun getServer(): ServerInfo? {
        return serverInfo
    }

    fun updateRelay(
        relayIp: String,
        relayUsername: String,
        relayPassword: String,
        relayPort: Int
    ) {
        val current = serverInfo ?: return

        serverInfo = current.copy(
            hasRelay = true,
            relayIp = relayIp,
            relayUsername = relayUsername,
            relayPassword = relayPassword,
            relayPort = relayPort
        )
    }

    fun clearServer() {
        serverInfo = null
    }
}