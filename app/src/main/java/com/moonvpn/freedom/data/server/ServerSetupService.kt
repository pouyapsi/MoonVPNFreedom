package com.moonvpn.freedom.data.server

class ServerSetupService(
    private val repository: ServerRepository =
        ServerRepositoryProvider.repository
) {

    fun save(
        host: String,
        port: Int,
        sshUser: String,
        sshPassword: String
    ): ServerConnectionInfo {

        val server =
            ServerConnectionInfo(
                host = host.trim(),
                port = port,
                sshUser = sshUser.trim(),
                sshPassword = sshPassword
            )

        repository.saveMainServer(server)

        return server
    }

    fun getSaved():
        ServerConnectionInfo? =
        repository.mainServer()
}