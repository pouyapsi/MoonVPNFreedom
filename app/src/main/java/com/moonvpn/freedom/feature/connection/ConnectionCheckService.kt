package com.moonvpn.freedom.feature.connection

import com.moonvpn.freedom.data.network.SshConnectionTester
import com.moonvpn.freedom.data.server.ServerRepository

class ConnectionCheckService(
    private val repository: ServerRepository,
    private val sshTester: SshConnectionTester =
        SshConnectionTester()
) {

    suspend fun check(
        route: ConnectionRoute
    ): ConnectionCheckResult {

        val target =
            ConnectionTargetFactory(repository)
                .create(route)
                ?: return ConnectionCheckResult(
                    success = false,
                    message = "Connection target is not configured."
                )

        return when (route) {

            ConnectionRoute.DIRECT -> {
                val ok =
                    sshTester.test(
                        target.mainServer
                    )

                ConnectionCheckResult(
                    success = ok,
                    message =
                        if (ok) {
                            "Direct SSH connection is ready."
                        } else {
                            "Direct SSH connection failed."
                        }
                )
            }

            ConnectionRoute.RELAY -> {
                val relay =
                    target.relayServer
                        ?: return ConnectionCheckResult(
                            success = false,
                            message = "Relay is not configured."
                        )

                val ok =
                    sshTester.test(relay)

                ConnectionCheckResult(
                    success = ok,
                    message =
                        if (ok) {
                            "Relay SSH connection is ready."
                        } else {
                            "Relay SSH connection failed."
                        }
                )
            }
        }
    }
}

data class ConnectionCheckResult(
    val success: Boolean,
    val message: String
)