package com.moonvpn.freedom.data.server

class ServerConfigurationService(
    private val repository: ServerRepository =
        ServerRepositoryProvider.repository
) {

    fun saveMainServer(
        server: ServerConnectionInfo
    ) {
        repository.setServer(server)
    }

    fun saveRelay(
        relay: ServerConnectionInfo?
    ) {
        repository.setRelay(relay)
    }

    fun getMainServer():
        ServerConnectionInfo? {
        return repository.getServer()
    }

    fun getRelay():
        ServerConnectionInfo? {
        return repository.getRelay()
    }

    fun clear() {
        repository.clear()
    }
}