package com.moonvpn.freedom.feature.vpn

import com.moonvpn.freedom.data.model.ServerInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ConnectException
import java.net.SocketTimeoutException

class PasarGuardOptimizationPolicyTest {
    @Test fun `policy applies only to PasarGuard servers`() {
        assertTrue(PasarGuardOptimizationPolicy.appliesTo(ServerInfo(panelName = "PasarGuard")))
        assertTrue(PasarGuardOptimizationPolicy.appliesTo(ServerInfo(panelName = "PASAR_GUARD")))
        assertFalse(PasarGuardOptimizationPolicy.appliesTo(ServerInfo(panelName = "3x-ui")))
        assertFalse(PasarGuardOptimizationPolicy.appliesTo(null))
    }

    @Test fun `PasarGuard trials expand mtu and mux without changing generic planner`() {
        val candidate = candidate("ws")
        val variants = PasarGuardOptimizationPolicy.tuningVariants(candidate, supportsMuxOverride = true)

        assertEquals(setOf(1280, 1320, 1360, 1400, 1420, 1460),
            variants.map { it.tuning.mtu }.toSet())
        assertEquals(setOf(2, 4, 8), variants.filter {
            it.tuning.mux == MuxPreference.ENABLED
        }.map { it.tuning.muxConcurrency }.toSet())
        assertTrue(variants.all { it.tuning.id == "original-1280" || it.tuning.id.startsWith("pg-") })
    }

    @Test fun `unsupported transports never receive a mux trial`() {
        val variants = PasarGuardOptimizationPolicy.tuningVariants(
            candidate("grpc"),
            supportsMuxOverride = false
        )
        assertTrue(variants.none { it.tuning.mux == MuxPreference.ENABLED })
    }

    @Test fun `only transient connection failures qualify for retry`() {
        assertTrue(PasarGuardSubscriptionLoader.isTransientNetworkFailure(SocketTimeoutException()))
        assertTrue(PasarGuardSubscriptionLoader.isTransientNetworkFailure(
            IllegalStateException("wrapped", ConnectException())
        ))
        assertFalse(PasarGuardSubscriptionLoader.isTransientNetworkFailure(
            IllegalStateException("Subscription endpoint returned 404.")
        ))
    }

    private fun candidate(network: String): XrayCandidate {
        val json = """{"outbounds":[{"tag":"proxy","protocol":"vless","settings":{"vnext":[{"address":"vpn.example.com","port":443}]},"streamSettings":{"network":"$network","security":"tls"}}]}"""
        return XrayCandidate("candidate", "candidate", json, "proxy")
    }
}
