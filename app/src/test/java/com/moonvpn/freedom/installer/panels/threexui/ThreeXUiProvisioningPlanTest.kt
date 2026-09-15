package com.moonvpn.freedom.installer.panels.threexui

import com.moonvpn.freedom.provisioning.InboundChoice
import com.moonvpn.freedom.provisioning.TunnelProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThreeXUiProvisioningPlanTest {
    @Test fun keepsEverySelectedInboundInWireOrder() {
        val requested = listOf(
            InboundChoice(TunnelProtocol.VLESS_REALITY, 24_001),
            InboundChoice(TunnelProtocol.VLESS_XHTTP, 24_002),
            InboundChoice(TunnelProtocol.HYSTERIA2, 24_003)
        )

        val plan = ThreeXUiProvisioningPlan.create(requested).getOrThrow()

        assertEquals(requested, plan.inbounds)
        assertEquals(
            "VLESS_REALITY|24001\nVLESS_XHTTP|24002\nHYSTERIA2|24003",
            plan.wireSpec()
        )
    }

    @Test fun rejectsDuplicatePortsInsteadOfDroppingAnInbound() {
        val result = ThreeXUiProvisioningPlan.create(
            listOf(
                InboundChoice(TunnelProtocol.VLESS_REALITY, 24_001),
                InboundChoice(TunnelProtocol.VLESS_XHTTP, 24_001)
            )
        )

        assertTrue(result.isFailure)
    }
}
