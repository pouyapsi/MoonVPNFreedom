package com.moonvpn.freedom.provisioning

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RelayForwardingPlanTest {
    @Test
    fun subscriptionPortIsForwardedAlongsidePanelAndInbounds() {
        val plan = RelayForwardingPlanFactory.create(
            inboundRecords = listOf("VLESS_REALITY:28690", "SHADOWSOCKS_2022:36292"),
            panelEndpoint = RelayHttpsEndpoint(37597, "/panel/"),
            subscriptionEndpoint = RelayHttpsEndpoint(2096, "/sub/token")
        )

        assertEquals(setOf(37597, 2096, 28690, 36292), plan.tcpPorts)
        assertEquals(setOf(36292), plan.udpPorts)
        assertEquals(2, plan.httpsTargets.size)
    }

    @Test
    fun subscriptionEndpointMustBelongToServerDomain() {
        assertNull(
            RelayHttpsEndpointResolver.fromSubscriptionUrl(
                "https://other.example:2096/sub/token",
                "vpn.example"
            )
        )
        assertTrue(
            RelayHttpsEndpointResolver.fromSubscriptionUrl(
                "https://vpn.example:2096/sub/token",
                "vpn.example"
            )?.port == 2096
        )
    }
}
