package com.moonvpn.freedom.feature.vpn

import com.moonvpn.freedom.data.model.ServerInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VpnRouteTrialPlannerTest {
    private val server = ServerInfo(
        ip = "1.1.1.1",
        relayIp = "2.2.2.2",
        hasRelay = true
    )

    @Test fun relayIsScreenedInsideThreeTrialBudget() {
        val candidates = listOf(
            evidence("direct-1", "1.1.1.1"),
            evidence("direct-2", "1.1.1.1"),
            evidence("direct-3", "1.1.1.1"),
            evidence("relay", "2.2.2.2")
        )

        val planned = VpnRouteTrialPlanner.coverAvailableRoutes(candidates, server, 3)

        assertEquals("direct-1", planned.first().candidate.id)
        assertTrue(planned.any { it.candidate.id == "relay" })
        assertEquals(3, planned.size)
    }

    @Test fun preferredRelayKeepsOneDirectComparison() {
        val candidates = listOf(
            evidence("relay", "2.2.2.2"),
            evidence("direct", "1.1.1.1"),
            evidence("relay-2", "2.2.2.2")
        )

        val planned = VpnRouteTrialPlanner.coverAvailableRoutes(candidates, server, 3)

        assertEquals(listOf("relay", "direct", "relay-2"), planned.map { it.candidate.id })
    }

    private fun evidence(id: String, address: String): LatencyEvidence {
        val json = """{"outbounds":[{"tag":"proxy","protocol":"vless","settings":{"vnext":[{"address":"$address","port":443}]},"streamSettings":{"network":"tcp","security":"tls"}}]}"""
        val candidate = XrayCandidate(id, id, json, "proxy")
        return LatencyEvidence(candidate, 3, 50.0, 5.0)
    }
}
