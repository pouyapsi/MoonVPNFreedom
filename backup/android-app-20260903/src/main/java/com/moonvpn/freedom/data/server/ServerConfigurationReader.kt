package com.moonvpn.freedom.data.server

class ServerConfigurationReader(
    private val repository: ServerRepository =
        ServerRepositoryProvider.repository
) {

    fun read(): ServerConfigurationSnapshot {

        return ServerConfigurationSnapshot(
            mainServer =
                repository.mainServer(),
            relayServer =
                repository.relayServer()
        )
    }
}