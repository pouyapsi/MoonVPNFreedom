package com.moonvpn.freedom.data.ssh

import com.moonvpn.freedom.data.model.ServerInfo

class SshConnectionManager {

    suspend fun testConnection(
        server: ServerInfo
    ): SshConnectionResult {

        if (server.ip.isBlank()) {
            return SshConnectionResult(
                success = false,
                message = "Server IP is empty."
            )
        }

        if (server.sshUsername.isBlank()) {
            return SshConnectionResult(
                success = false,
                message = "SSH username is empty."
            )
        }

        if (server.sshPassword.isBlank()) {
            return SshConnectionResult(
                success = false,
                message = "SSH password is empty."
            )
        }

        if (server.sshPort !in 1..65535) {
            return SshConnectionResult(
                success = false,
                message = "SSH port is invalid."
            )
        }

        /*
         * Actual SSH implementation will be added after
         * selecting and reviewing the SSH library.
         *
         * IMPORTANT:
         * No server-side command is executed here yet.
         */

        return SshConnectionResult(
            success = false,
            message = "SSH transport is not connected yet."
        )
    }
}
