package com.moonvpn.freedom.provisioning

import com.moonvpn.freedom.installer.PanelType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom

class PanelCapabilitiesTest {
    @Test
    fun everyPanelHasStructuredCapabilities() {
        PanelType.entries.forEach {
            assertTrue(PanelCapabilityMatrix.forPanel(it).protocols.isNotEmpty())
        }
    }

    @Test
    fun wireGuardIsOnlyOfferedWhereVerified() {
        assertTrue(TunnelProtocol.WIREGUARD in
            PanelCapabilityMatrix.forPanel(PanelType.PASARGUARD).protocols)
        assertTrue(TunnelProtocol.WIREGUARD in
            PanelCapabilityMatrix.forPanel(PanelType.THREE_X_UI).protocols)
        assertFalse(TunnelProtocol.WIREGUARD in
            PanelCapabilityMatrix.forPanel(PanelType.MARZBAN).protocols)
    }

    @Test
    fun iranRecommendationAlwaysBelongsToSelectedPanel() {
        PanelType.entries.forEach { panel ->
            val supported = PanelCapabilityMatrix.forPanel(panel).protocols
            assertTrue(IranInboundRecommender.recommend(panel).all(supported::contains))
        }
    }

    @Test
    fun allocatedPortsAreUniqueAndAvoidOccupiedAndReserved() {
        val ports = SecurePortAllocator.allocate(
            count = 10,
            occupied = setOf(22, 25_000),
            random = SecureRandom(byteArrayOf(1, 2, 3, 4))
        )
        assertEquals(10, ports.toSet().size)
        assertFalse(22 in ports)
        assertFalse(25_000 in ports)
        assertTrue(ports.all { it in 20_000..60_000 })
    }

    @Test
    fun hostSettingsUseDomainAndUniquePorts() {
        val settings = HostSettingsPlanner.create(
            "vpn.example.com",
            listOf(
                InboundChoice(TunnelProtocol.VLESS_REALITY, 24001),
                InboundChoice(TunnelProtocol.VLESS_XHTTP, 24002)
            )
        )
        assertEquals("www.cloudflare.com", settings[0].sni)
        assertEquals("inbound_default", settings[0].security)
        assertEquals("vpn.example.com", settings[1].host)
        assertEquals("tls", settings[1].security)
    }
}
