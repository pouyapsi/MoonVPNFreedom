package com.moonvpn.freedom.feature.connection

import com.moonvpn.freedom.data.network.SshConnectionManager
import com.moonvpn.freedom.data.server.ServerRepository

class RouteConnectionService(
    private val repository: ServerRepository,
    private val manager: SshConnectionManager =
        SshConnectionManager()
) {

    suspend fun checkDirect():
        ConnectionCheckResult {

        val server =
            repository.mainServer()
                ?: return ConnectionCheckResult(
                    success = false,
                    message = "Main server is not configured."
                )

        val result =
            manager.check(server)

        return ConnectionCheckResult(
            success =
                result.status.name == "CONNECTED",
            message =
                result.message
                    ?: "Direct connection failed."
        )
    }

    suspend fun checkRelay():
        ConnectionCheckResult {

        val relay =
            repository.relayServer()
                ?: return ConnectionCheckResult(
                    success = false,
                    message = "Relay server is not configured."
                )

        val result =
            manager.check(relay)

        return ConnectionCheckResult(
            success =
                result.status.name == "CONNECTED",
            message =
                result.message
                    ?: "Relay connection failed."
        )
    }
}