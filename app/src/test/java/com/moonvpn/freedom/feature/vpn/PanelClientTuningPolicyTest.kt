package com.moonvpn.freedom.feature.vpn

import com.moonvpn.freedom.data.model.ServerInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PanelClientTuningPolicyTest {
    @Test fun `3x-ui receives the expanded mtu and mux matrix`() {
        val variants = ThreeXUiOptimizationPolicy.tuningVariants(
            candidate("ws"),
            supportsMuxOverride = true
        )
        assertExpandedMatrix(variants)
        assertTrue(ThreeXUiOptimizationPolicy.appliesTo(ServerInfo(panelName = "THREE_X_UI")))
    }

    @Test fun `Marzban receives the expanded mtu and mux matrix`() {
        val variants = MarzbanOptimizationPolicy.tuningVariants(
            candidate("ws"),
            supportsMuxOverride = true
        )
        assertExpandedMatrix(variants)
        assertTrue(MarzbanOptimizationPolicy.appliesTo(ServerInfo(panelName = "MARZBAN")))
    }

    @Test fun `grpc remains free of mux trials for both panels`() {
        val candidate = candidate("grpc")
        assertTrue(ThreeXUiOptimizationPolicy.tuningVariants(candidate, false)
            .none { it.tuning.mux == MuxPreference.ENABLED })
        assertTrue(MarzbanOptimizationPolicy.tuningVariants(candidate, false)
            .none { it.tuning.mux == MuxPreference.ENABLED })
    }

    @Test fun `unknown panels keep the original bounded planner`() {
        val variants = PanelClientTuningPolicy.tuningVariants(
            ServerInfo(panelName = "OTHER"),
            candidate("ws")
        )
        assertEquals(setOf(1280, 1360, 1420), variants.map { it.tuning.mtu }.toSet())
        assertEquals(setOf(4), variants.filter {
            it.tuning.mux == MuxPreference.ENABLED
        }.map { it.tuning.muxConcurrency }.toSet())
    }

    private fun assertExpandedMatrix(variants: List<XrayCandidate>) {
        assertEquals(ExpandedMtuMuxTrialFactory.mtuValues, variants.map { it.tuning.mtu }.toSet())
        assertEquals(ExpandedMtuMuxTrialFactory.muxValues, variants.filter {
            it.tuning.mux == MuxPreference.ENABLED
        }.map { it.tuning.muxConcurrency }.toSet())
    }

    private fun candidate(network: String): XrayCandidate {
        val json = """{"outbounds":[{"tag":"proxy","protocol":"vless","settings":{"vnext":[{"address":"vpn.example.com","port":443}]},"streamSettings":{"network":"$network","security":"tls"}}]}"""
        return XrayCandidate("candidate", "candidate", json, "proxy")
    }
}
