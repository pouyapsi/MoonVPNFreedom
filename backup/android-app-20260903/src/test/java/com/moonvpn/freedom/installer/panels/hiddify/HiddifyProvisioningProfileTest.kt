package com.moonvpn.freedom.installer.panels.hiddify

import com.moonvpn.freedom.provisioning.InboundChoice
import com.moonvpn.freedom.provisioning.TunnelProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HiddifyProvisioningProfileTest {
    @Test fun mapsEverySupportedSelectionToAnExactHiddifyProfile() {
        val selections = listOf(
            InboundChoice(TunnelProtocol.VLESS_REALITY, 24_001),
            InboundChoice(TunnelProtocol.VLESS_TLS, 24_002),
            InboundChoice(TunnelProtocol.VLESS_XHTTP, 24_003),
            InboundChoice(TunnelProtocol.VLESS_GRPC, 24_004),
            InboundChoice(TunnelProtocol.VMESS_WEBSOCKET, 24_005),
            InboundChoice(TunnelProtocol.TROJAN_TLS, 24_006),
            InboundChoice(TunnelProtocol.SHADOWSOCKS_2022, 24_007),
            InboundChoice(TunnelProtocol.HYSTERIA2, 24_008),
            InboundChoice(TunnelProtocol.TUIC_V5, 24_009)
        )

        assertEquals(
            "vless_reality,vless_tls,vless_xhttp,vless_grpc,vmess_ws,trojan_tls," +
                "shadowsocks_2022,hysteria2,tuic_v5",
            HiddifyProvisioningProfile.serialize(selections).getOrThrow()
        )
    }

    @Test fun usesAConservativeDefaultForLegacyEmptyCheckpoints() {
        assertEquals(
            "vless_reality,vless_xhttp,hysteria2",
            HiddifyProvisioningProfile.serialize(emptyList()).getOrThrow()
        )
    }

    @Test fun rejectsProtocolsThatHiddifyCannotProvision() {
        val result = HiddifyProvisioningProfile.serialize(
            listOf(InboundChoice(TunnelProtocol.OPENVPN, 24_001))
        )
        assertTrue(result.isFailure)
    }
}
