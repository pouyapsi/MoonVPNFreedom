package com.moonvpn.freedom.provisioning

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DualDomainConnectionPolicyTest {
    @Test
    fun optionalDirectRouteKeepsPrimaryTlsIdentity() {
        val endpoints = DualDomainConnectionPolicy.endpoints(
            primaryDomain = "relay.example.com",
            directDomain = "direct.example.com"
        )

        assertEquals(2, endpoints.size)
        assertEquals("relay.example.com", endpoints[0].address)
        assertEquals("relay.example.com", endpoints[0].tlsServerName)
        assertEquals("direct.example.com", endpoints[1].address)
        assertEquals("relay.example.com", endpoints[1].tlsServerName)
    }

    @Test
    fun blankDirectDomainKeepsSingleRoute() {
        val endpoints = DualDomainConnectionPolicy.endpoints("panel.example.com", "")

        assertEquals(1, endpoints.size)
        assertNull(DualDomainConnectionPolicy.optionalDomainError("panel.example.com", ""))
    }

    @Test
    fun directHostSettingsChangeOnlyConnectionAddress() {
        val settings = DualDomainConnectionPolicy.hostSettings(
            primaryDomain = "relay.example.com",
            directDomain = "direct.example.com",
            choices = listOf(InboundChoice(TunnelProtocol.VLESS_XHTTP, 24_002))
        )

        assertEquals(2, settings.size)
        assertEquals("relay.example.com", settings[0].setting.address)
        assertEquals("direct.example.com", settings[1].setting.address)
        assertEquals("relay.example.com", settings[1].setting.sni)
        assertEquals("relay.example.com", settings[1].setting.host)
    }
}
