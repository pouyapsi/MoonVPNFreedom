package com.moonvpn.freedom.data.server

class ServerConfigurationService(
    private val repository: ServerRepository =
        ServerRepositoryProvider.repository
) {

    fun saveMainServer(
        server: ServerConnectionInfo
    ) {
        repository.saveMainServer(server)
    }

    fun saveRelay(
        relay: ServerConnectionInfo?
    ) {
        repository.saveRelayServer(relay)
    }

    fun getMainServer():
        ServerConnectionInfo? {
        return repository.mainServer()
    }

    fun getRelay():
        ServerConnectionInfo? {
        return repository.relayServer()
    }

    fun clear() {
        repository.clear()
    }
}
