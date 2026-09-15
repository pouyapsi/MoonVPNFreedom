package com.moonvpn.freedom.data.relay

import com.moonvpn.freedom.data.network.NetworkQualityTester
import com.moonvpn.freedom.data.server.RelayConnectionInfo
import com.moonvpn.freedom.data.server.ServerConnectionInfo

class RelayEvaluationService(
    private val clientTester: NetworkQualityTester =
        NetworkQualityTester(),
    private val relayTester: RelayServerPathTester =
        RelayServerPathTester()
) {

    suspend fun evaluate(
        relay: RelayConnectionInfo,
        server: ServerConnectionInfo
    ): RelayPathReport {

        val clientToRelay = clientTester.test(
            host = relay.host,
            port = relay.port
        )

        val relayToServer = relayTester.test(
            relay = relay,
            server = server
        )

        return RelayPathReport(
            relayToServer = relayToServer,
            clientToRelay = clientToRelay
        )
    }
}