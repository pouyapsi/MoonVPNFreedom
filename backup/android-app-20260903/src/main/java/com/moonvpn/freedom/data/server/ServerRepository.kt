package com.moonvpn.freedom.data.server

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class ServerRepository {

    private val _state =
        MutableStateFlow(ServerRepositoryState())

    val state: StateFlow<ServerRepositoryState> =
        _state.asStateFlow()

    fun saveMainServer(
        server: ServerConnectionInfo
    ) {
        _state.value =
            _state.value.copy(
                mainServer = server
            )
    }

    fun saveRelayServer(
        server: ServerConnectionInfo?
    ) {
        _state.value =
            _state.value.copy(
                relayServer = server
            )
    }

    fun mainServer(): ServerConnectionInfo? =
        _state.value.mainServer

    fun relayServer(): ServerConnectionInfo? =
        _state.value.relayServer

    fun clear() {
        _state.value =
            ServerRepositoryState()
    }
}