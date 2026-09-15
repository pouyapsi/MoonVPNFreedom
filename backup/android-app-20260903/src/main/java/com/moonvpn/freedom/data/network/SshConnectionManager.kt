package com.moonvpn.freedom.data.network

import com.moonvpn.freedom.data.server.ServerConnectionInfo

class SshConnectionManager(
    private val tester: SshConnectionTester =
        SshConnectionTester()
) {

    suspend fun check(
        server: ServerConnectionInfo
    ): SshConnectionState {

        return try {
            val connected =
                tester.test(server)

            if (connected) {
                SshConnectionState(
                    status = SshConnectionStatus.CONNECTED,
                    message = "SSH connection successful."
                )
            } else {
                SshConnectionState(
                    status = SshConnectionStatus.FAILED,
                    message = "SSH authentication or command failed."
                )
            }
        } catch (e: Exception) {
            SshConnectionState(
                status = SshConnectionStatus.FAILED,
                message =
                    e.message ?: "SSH connection failed."
            )
        }
    }
}