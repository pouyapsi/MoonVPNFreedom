package com.moonvpn.freedom.data.ssh

import com.moonvpn.freedom.data.server.ServerConnectionInfo

interface SshCommandRepository {

    suspend fun execute(
        server: ServerConnectionInfo,
        command: String
    ): SshCommandResult
}