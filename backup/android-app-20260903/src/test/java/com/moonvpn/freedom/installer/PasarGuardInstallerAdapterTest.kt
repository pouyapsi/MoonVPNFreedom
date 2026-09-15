package com.moonvpn.freedom.installer

import com.moonvpn.freedom.provisioning.InboundChoice
import com.moonvpn.freedom.provisioning.TunnelProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PasarGuardInstallerAdapterTest {
    private val adapter = PasarGuardInstallerAdapter()

    @Test
    fun enforcesCurrentOwnerPasswordPolicy() {
        assertTrue(adapter.validOwnerPassword("ABcdefghij12!"))
        assertTrue(adapter.validOwnerPassword("12345678Ab@Owner"))
        assertFalse(adapter.validOwnerPassword("Abcdefghij1!"))
        assertFalse(adapter.validOwnerPassword("12345678AB"))
        assertFalse(adapter.validOwnerPassword("ABCDEFGHIJK1!"))
        assertFalse(adapter.validOwnerPassword("abcdefghijk1!"))
        assertFalse(adapter.validOwnerPassword("Abcdefghijkl!"))
    }

    @Test
    fun parsesEveryProvisionedInboundFromInstallerOutput() {
        val output = """
            ordinary installer output
            MOON_INBOUND=VLESS_REALITY:24001
            MOON_INBOUND=VMESS_WEBSOCKET:24002
            MOON_INBOUND=HYSTERIA2:24003
            MOON_INBOUND=WIREGUARD:24004
            MOON_DELIVERY_EVIDENCE=host,subscription,endpoint,user_deleted
        """.trimIndent()

        assertEquals(
            listOf(
                InboundChoice(TunnelProtocol.VLESS_REALITY, 24001),
                InboundChoice(TunnelProtocol.VMESS_WEBSOCKET, 24002),
                InboundChoice(TunnelProtocol.HYSTERIA2, 24003),
                InboundChoice(TunnelProtocol.WIREGUARD, 24004)
            ),
            adapter.parseProvisionedInbounds(output)
        )
    }

    @Test
    fun ignoresMalformedProvisioningMarkers() {
        val output = """
            MOON_INBOUND=NOT_A_PROTOCOL:24001
            MOON_INBOUND=VLESS_REALITY:not-a-port
            MOON_INBOUND=VLESS_GRPC:25000
        """.trimIndent()

        assertEquals(
            listOf(InboundChoice(TunnelProtocol.VLESS_GRPC, 25000)),
            adapter.parseProvisionedInbounds(output)
        )
    }
}
