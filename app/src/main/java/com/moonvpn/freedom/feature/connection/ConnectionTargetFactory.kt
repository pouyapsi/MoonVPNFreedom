package com.moonvpn.freedom.feature.connection

import com.moonvpn.freedom.data.server.ServerRepository

class ConnectionTargetFactory(
    private val repository: ServerRepository
) {

    fun create(
        route: ConnectionRoute
    ): ConnectionTarget? {

        val state =
            repository.state.value

        val main =
            state.mainServer
                ?: return null

        val relay =
            if (route == ConnectionRoute.RELAY) {
                state.relayServer
            } else {
                null
            }

        if (
            route == ConnectionRoute.RELAY &&
            relay == null
        ) {
            return null
        }

        return ConnectionTarget(
            route = route,
            mainServer = main,
            relayServer = relay
        )
    }
}