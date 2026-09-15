package com.moonvpn.freedom.data.network

import com.moonvpn.freedom.data.server.ServerConnectionInfo

class RelayRouteProbe(
    private val sshProbe: SshNetworkProbe =
        SshNetworkProbe()
) {

    suspend fun measure(
        relay: ServerConnectionInfo,
        mainServerHost: String,
        mainServerPort: Int
    ): RouteHopMeasurement {

        val result =
            sshProbe.probe(
                sourceServer = relay,
                destinationHost = mainServerHost,
                destinationPort = mainServerPort
            )

        return RouteHopMeasurement(
            source = relay.host,
            destination = mainServerHost,
            result = result
        )
    }
}