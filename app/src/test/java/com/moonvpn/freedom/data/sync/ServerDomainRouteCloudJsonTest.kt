package com.moonvpn.freedom.data.sync

import com.moonvpn.freedom.data.model.ServerInfo
import org.junit.Assert.assertEquals
import org.junit.Test

class ServerDomainRouteCloudJsonTest {
    @Test fun routeDomainsAndForwardedPortsSurviveCloudRoundTrip() {
        val original = ServerInfo(
            id = "main",
            ip = "91.228.186.211",
            domain = "panel.example.com",
            directDomains = listOf("direct-one.example.com", "direct-two.example.com"),
            relayDomains = listOf("relay-one.example.net"),
            relayForwardedPorts = listOf(443, 39137, 48752)
        )

        val restored = original.toCloudJson().toCloudServerInfo()

        assertEquals(original.directDomains, restored.directDomains)
        assertEquals(original.relayDomains, restored.relayDomains)
        assertEquals(original.relayForwardedPorts, restored.relayForwardedPorts)
    }
}
