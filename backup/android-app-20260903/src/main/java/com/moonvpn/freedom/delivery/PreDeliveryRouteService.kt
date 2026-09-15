package com.moonvpn.freedom.delivery

import com.moonvpn.freedom.data.network.ConnectionPath
import com.moonvpn.freedom.data.network.NetworkEndpoint
import com.moonvpn.freedom.data.network.NetworkQualityScorer
import com.moonvpn.freedom.data.network.NetworkQualityTestResult
import com.moonvpn.freedom.data.network.NetworkQualityTester
import com.moonvpn.freedom.data.network.PathSelectionResult
import com.moonvpn.freedom.data.network.PathSelector
import com.moonvpn.freedom.data.network.SshNetworkProbe
import com.moonvpn.freedom.data.server.ServerConnectionInfo

class PreDeliveryRouteService(
    private val tester: NetworkQualityTester = NetworkQualityTester(),
    private val sshProbe: SshNetworkProbe = SshNetworkProbe(),
    private val scorer: NetworkQualityScorer = NetworkQualityScorer(),
    private val selector: PathSelector = PathSelector()
) {
    suspend fun select(
        main: ServerConnectionInfo,
        relay: ServerConnectionInfo?
    ): PathSelectionResult {
        val direct = tester.test(main.host, main.port)
        val relayResult = relay?.let {
            val clientToRelay = tester.test(it.host, it.port)
            if (!clientToRelay.reachable) clientToRelay else {
                val secondHop = sshProbe.probe(it, main.host, main.port)
                val combined = secondHop.copy(
                    latencyMs = listOfNotNull(
                        clientToRelay.averageLatencyMs,
                        secondHop.latencyMs
                    ).sum(),
                    jitterMs = listOfNotNull(
                        clientToRelay.jitterMs,
                        secondHop.jitterMs
                    ).sum(),
                    packetLossPercent = maxOf(
                        clientToRelay.packetLossPercent ?: 100.0,
                        secondHop.packetLossPercent ?: 100.0
                    )
                )
                NetworkQualityTestResult(combined, scorer.score(combined))
            }
        }
        return selector.select(direct, relayResult)
    }
}
