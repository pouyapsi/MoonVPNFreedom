package com.moonvpn.freedom.feature.vpn

import com.moonvpn.freedom.data.model.ServerInfo
import com.moonvpn.freedom.data.network.BenchmarkSample
import com.moonvpn.freedom.data.network.NetworkBenchmarkResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class XrayTuningPlannerTest {
    @Test fun grpcLikeTransportNeverGetsClientMuxTrial() {
        val candidate = candidate("grpc", "1.1.1.1", "grpc", "vless")
        assertTrue(XrayTuningPlanner.tuningVariants(candidate, supportsMuxOverride = false)
            .none { it.tuning.mux == MuxPreference.ENABLED })
    }

    @Test fun websocketGetsBoundedMuxAndMtuTrials() {
        val candidate = candidate("ws", "1.1.1.1", "ws", "vless")
        val variants = XrayTuningPlanner.tuningVariants(candidate, supportsMuxOverride = true)
        assertEquals(setOf(1280, 1360, 1420), variants.map { it.tuning.mtu }.toSet())
        assertEquals(1, variants.count { it.tuning.mux == MuxPreference.ENABLED })
        assertTrue(variants.size <= 5)
    }

    @Test fun directRouteWinsWhenCloseEnoughToRelay() {
        val server = ServerInfo(ip = "1.1.1.1", relayIp = "2.2.2.2", hasRelay = true)
        val relay = measured(candidate("relay", "2.2.2.2", "ws", "vless"), 90.0)
        val direct = measured(candidate("direct", "1.1.1.1", "tcp", "vless"), 82.0)
        val selected = XrayTuningPlanner.preferDirect(listOf(relay, direct), server) {
            if (it.candidate.id == "direct") VpnRouteKind.DIRECT else VpnRouteKind.RELAY
        }
        assertEquals("direct", selected?.candidate?.id)
    }

    private fun candidate(id: String, address: String, network: String, protocol: String): XrayCandidate {
        val json = """{"outbounds":[{"tag":"proxy","protocol":"$protocol","settings":{"vnext":[{"address":"$address","port":443}]},"streamSettings":{"network":"$network","security":"tls"}}]}"""
        return XrayCandidate(id, id, json, "proxy")
    }

    private fun measured(candidate: XrayCandidate, score: Double): AutomaticConfigResult {
        val sample = BenchmarkSample(50.0, 5.0, 0.0, 10_000.0, 5_000.0)
        val benchmark = NetworkBenchmarkResult(listOf(sample), 50.0, 5.0, 0.0,
            10_000.0, 5_000.0, score)
        return AutomaticConfigResult(candidate, LatencyEvidence(candidate, 3, 50.0, 5.0),
            benchmark, score = score)
    }
}
