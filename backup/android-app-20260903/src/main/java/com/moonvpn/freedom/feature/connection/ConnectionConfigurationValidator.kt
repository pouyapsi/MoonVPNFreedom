package com.moonvpn.freedom.feature.connection

import com.moonvpn.freedom.data.server.ServerRepository

data class ConnectionConfigurationValidation(
    val valid: Boolean,
    val message: String? = null
)

class ConnectionConfigurationValidator(
    private val repository: ServerRepository
) {

    fun validate(
        route: ConnectionRoute
    ): ConnectionConfigurationValidation {

        val state =
            repository.state.value

        if (state.mainServer == null) {
            return ConnectionConfigurationValidation(
                valid = false,
                message = "Main server is not configured."
            )
        }

        if (
            route == ConnectionRoute.RELAY &&
            state.relayServer == null
        ) {
            return ConnectionConfigurationValidation(
                valid = false,
                message = "Relay server is not configured."
            )
        }

        return ConnectionConfigurationValidation(
            valid = true
        )
    }
}