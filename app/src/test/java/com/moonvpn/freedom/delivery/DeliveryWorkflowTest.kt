package com.moonvpn.freedom.delivery

import com.moonvpn.freedom.data.license.PlanType
import com.moonvpn.freedom.data.network.ConnectionPath
import com.moonvpn.freedom.data.network.NetworkProbeResult
import com.moonvpn.freedom.data.network.NetworkQualityScore
import com.moonvpn.freedom.data.network.NetworkQualityTestResult
import com.moonvpn.freedom.data.network.PathSelector
import com.moonvpn.freedom.installer.PanelType
import com.moonvpn.freedom.provisioning.InboundChoice
import com.moonvpn.freedom.provisioning.TunnelProtocol
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeliveryWorkflowTest {
    @Test
    fun higherQualityScoreWins() {
        val direct = quality(90.0)
        val relay = quality(40.0)
        assertEquals(ConnectionPath.DIRECT, PathSelector().select(direct, relay).selectedPath)
    }

    @Test
    fun testSubscriptionIsDeletedEvenAfterProbeFailure() = runBlocking {
        var deleted = false
        val result = TestSubscriptionWorkflow().execute(object : TestSubscriptionAdapter {
            override suspend fun create(validitySeconds: Int) =
                TestSubscription("test_user", "https://example.com/sub")
            override suspend fun fetch(subscription: TestSubscription) = true
            override suspend fun probe(subscription: TestSubscription): Boolean {
                error("probe failed")
            }
            override suspend fun delete(subscription: TestSubscription): Boolean {
                deleted = true
                return true
            }
        })
        assertTrue(deleted)
        assertTrue(result.deleted)
    }

    @Test
    fun freeDeliveryDoesNotRequireIpEnforcement() {
        val report = DeliveryGate.createReport(
            DeliveryRequest(
                PlanType.FREE,
                PanelType.MARZBAN,
                "https://panel.example.com",
                "admin",
                "secret",
                listOf(InboundChoice(TunnelProtocol.VLESS_REALITY, 24000)),
                ConnectionPath.DIRECT,
                listOf(HealthCheck("all", true)),
                SubscriptionTestResult(true, true, true, true, "ok"),
                freeValidityDays = 7,
                subscriptionUrl = "https://panel.example.com/sub/free-seven-day"
            )
        )
        assertTrue(report.ready)
        assertEquals("https://panel.example.com/sub/free-seven-day", report.subscriptionUrl)
    }

    @Test
    fun plusHiddifyDeliveryCanUseVerifiedAdminDashboardWithoutInbounds() {
        val report = DeliveryGate.createReport(
            DeliveryRequest(
                PlanType.PLUS,
                PanelType.HIDDIFY,
                "https://hiddify.example.com/admin/",
                "",
                "",
                emptyList(),
                ConnectionPath.DIRECT,
                listOf(
                    HealthCheck("Panel service", true),
                    HealthCheck("Public HTTPS", true),
                    HealthCheck("Admin dashboard", true)
                ),
                SubscriptionTestResult(
                    success = true,
                    subscriptionFetched = true,
                    endpointReachable = true,
                    deleted = true,
                    message = "The administrator dashboard passed verification."
                )
            )
        )
        assertTrue(report.ready)
        assertEquals(PanelType.HIDDIFY, report.panel)
        assertTrue(report.inbounds.isEmpty())
    }

    private fun quality(score: Double) = NetworkQualityTestResult(
        NetworkProbeResult(
            host = "example.com",
            port = 443,
            reachable = true,
            latencyMs = 20.0,
            jitterMs = 1.0,
            packetLossPercent = 0.0,
            samples = 3
        ),
        NetworkQualityScore(score, score, score, score)
    )
}
