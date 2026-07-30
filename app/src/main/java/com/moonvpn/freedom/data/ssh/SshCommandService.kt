package com.moonvpn.freedom.data.ssh

import com.moonvpn.freedom.data.server.ServerConnectionInfo

class SshCommandService(
    private val repository: SshCommandRepository =
        SshCommandRepositoryImpl()
) {

    suspend fun execute(
        server: ServerConnectionInfo,
        command: String
    ): SshCommandResult {
        return repository.execute(
            server = server,
            command = command
        )
    }
}