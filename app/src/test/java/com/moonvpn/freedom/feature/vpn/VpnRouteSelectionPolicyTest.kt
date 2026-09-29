package com.moonvpn.freedom.feature.vpn

import com.moonvpn.freedom.data.model.ServerInfo
import com.moonvpn.freedom.data.network.BenchmarkSample
import com.moonvpn.freedom.data.network.NetworkBenchmarkResult
import org.junit.Assert.assertEquals
import org.junit.Test

class VpnRouteSelectionPolicyTest {
    private val server = ServerInfo(ip = "1.1.1.1", relayIp = "2.2.2.2", hasRelay = true)

    @Test fun lowSpeedDirectPathUsesRelayWhenRealTransferImproves() {
        val relay = measured("relay", 90.0, 3_000.0, 180.0, 20.0, 0.0)
        val direct = measured("direct", 84.0, 2_000.0, 120.0, 12.0, 0.0)

        assertEquals("relay", select(relay, direct)?.candidate?.id)
    }

    @Test fun relayIsRejectedWhenExtraLossMakesItUnreliable() {
        val relay = measured("relay", 90.0, 4_000.0, 180.0, 20.0, 2.0)
        val direct = measured("direct", 84.0, 2_000.0, 120.0, 12.0, 0.0)

        assertEquals("direct", select(relay, direct)?.candidate?.id)
    }

    @Test fun directRemainsPreferredWithoutMeaningfulRelaySpeedGain() {
        val relay = measured("relay", 90.0, 2_100.0, 160.0, 20.0, 0.0)
        val direct = measured("direct", 84.0, 2_000.0, 120.0, 12.0, 0.0)

        assertEquals("direct", select(relay, direct)?.candidate?.id)
    }

    private fun select(
        relay: AutomaticConfigResult,
        direct: AutomaticConfigResult
    ): AutomaticConfigResult? = VpnRouteSelectionPolicy.select(
        listOf(relay, direct), server, 12.0
    ) { if (it.candidate.id == "relay") VpnRouteKind.RELAY else VpnRouteKind.DIRECT }

    private fun measured(
        id: String,
        score: Double,
        down: Double,
        latency: Double,
        jitter: Double,
        loss: Double
    ): AutomaticConfigResult {
        val candidate = XrayCandidate(id, id, "{}", "proxy")
        val sample = BenchmarkSample(latency, jitter, loss, down, down / 2)
        val benchmark = NetworkBenchmarkResult(
            listOf(sample), latency, jitter, loss, down, down / 2, score
        )
        return AutomaticConfigResult(
            candidate,
            LatencyEvidence(candidate, 3, latency, jitter),
            benchmark,
            score = score
        )
    }
}
