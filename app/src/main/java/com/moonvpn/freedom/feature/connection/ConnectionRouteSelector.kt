package com.moonvpn.freedom.feature.connection

import com.moonvpn.freedom.data.server.ServerRepository

class ConnectionRouteSelector(
    private val repository: ServerRepository
) {

    fun availableRoutes(): List<ConnectionRoute> {

        val state =
            repository.state.value

        return buildList {
            if (state.mainServer != null) {
                add(ConnectionRoute.DIRECT)
            }

            if (
                state.mainServer != null &&
                state.relayServer != null
            ) {
                add(ConnectionRoute.RELAY)
            }
        }
    }
}