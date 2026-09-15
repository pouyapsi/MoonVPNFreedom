package com.moonvpn.freedom.data.network

import com.moonvpn.freedom.data.server.ServerConnectionInfo

class SshConnectionTester(
    private val executor: SshCommandExecutor =
        SshCommandExecutor()
) {

    suspend fun test(
        server: ServerConnectionInfo
    ): Boolean {

        val result =
            executor.executeDetailed(
                server = server,
                command = "printf 'MOONVPN_SSH_OK'"
            )

        return result.success &&
            result.stdout.trim() ==
                "MOONVPN_SSH_OK"
    }
}