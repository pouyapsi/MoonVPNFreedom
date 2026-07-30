package com.moonvpn.freedom.data.ssh

import com.moonvpn.freedom.data.server.ServerConnectionInfo

class SshConnectionService(
    private val repository: SshClientRepository =
        SshClientRepositoryImpl()
) {

    suspend fun test(
        server: ServerConnectionInfo
    ): SshConnectionResult {
        return repository.testConnection(server)
    }
}