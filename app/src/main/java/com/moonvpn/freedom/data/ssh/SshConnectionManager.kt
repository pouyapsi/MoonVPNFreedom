package com.moonvpn.freedom.data.ssh

import com.moonvpn.freedom.data.model.ServerInfo

class SshConnectionManager {

    suspend fun testConnection(
        server: ServerInfo
    ): SshConnectionResult {

        if (server.ip.isBlank()) {
            return SshConnectionResult.Failed(
                "Server IP is empty."
            )
        }

        if (server.sshUsername.isBlank()) {
            return SshConnectionResult.Failed(
                "SSH username is empty."
            )
        }

        if (server.sshPassword.isBlank()) {
            return SshConnectionResult.Failed(
                "SSH password is empty."
            )
        }

        if (server.sshPort !in 1..65535) {
            return SshConnectionResult.Failed(
                "SSH port is invalid."
            )
        }

        /*
         * Actual SSH implementation will be added after
         * selecting and reviewing the SSH library.
         *
         * IMPORTANT:
         * No server-side command is executed here yet.
         */

        return SshConnectionResult.Failed(
            "SSH transport is not connected yet."
        )
    }
}