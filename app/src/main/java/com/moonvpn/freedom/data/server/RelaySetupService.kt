package com.moonvpn.freedom.data.server

class RelaySetupService(
    private val repository: ServerRepository =
        ServerRepositoryProvider.repository
) {

    fun save(
        host: String,
        port: Int,
        sshUser: String,
        sshPassword: String
    ): ServerConnectionInfo {

        val relay =
            ServerConnectionInfo(
                host = host.trim(),
                port = port,
                sshUser = sshUser.trim(),
                sshPassword = sshPassword
            )

        repository.saveRelayServer(relay)

        return relay
    }

    fun getSaved():
        ServerConnectionInfo? =
        repository.relayServer()
}