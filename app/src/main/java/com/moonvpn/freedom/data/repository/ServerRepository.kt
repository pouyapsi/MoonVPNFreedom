package com.moonvpn.freedom.data.repository

import com.moonvpn.freedom.data.model.ServerInfo

/**
 * In-memory compatibility store used by the current Compose wizard.
 * SSH passwords must not be written to ordinary preferences or backups.
 */
object ServerRepository {
    private var server: ServerInfo? = null

    fun saveServer(value: ServerInfo) {
        server = value
    }

    fun getServer(): ServerInfo? = server

    fun updateRelay(
        relayIp: String,
        relayUsername: String,
        relayPassword: String,
        relayPort: Int
    ) {
        val current = checkNotNull(server) {
            "Main server must be saved before relay configuration."
        }

        server = current.copy(
            hasRelay = true,
            relayIp = relayIp,
            relayUsername = relayUsername,
            relayPassword = relayPassword,
            relayPort = relayPort
        )
    }

    fun disableRelay() {
        server = server?.copy(
            hasRelay = false,
            relayIp = "",
            relayUsername = "",
            relayPassword = "",
            relayPort = 22
        )
    }

    fun clear() {
        server = null
    }

    fun clearSecrets() {
        server = server?.copy(
            sshPassword = "",
            panelPassword = "",
            relayPassword = ""
        )
    }
}
