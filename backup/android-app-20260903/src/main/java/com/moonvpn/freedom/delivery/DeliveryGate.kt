package com.moonvpn.freedom.delivery

import com.moonvpn.freedom.data.license.PlanType
import com.moonvpn.freedom.data.network.ConnectionPath
import com.moonvpn.freedom.installer.PanelType
import com.moonvpn.freedom.provisioning.FreePlanPolicy
import com.moonvpn.freedom.provisioning.InboundChoice

data class DeliveryRequest(
    val plan: PlanType,
    val panel: PanelType,
    val panelUrl: String,
    val panelUsername: String,
    val panelPassword: String,
    val inbounds: List<InboundChoice>,
    val selectedPath: ConnectionPath,
    val healthChecks: List<HealthCheck>,
    val subscriptionTest: SubscriptionTestResult,
    val freeValidityDays: Long? = null,
    val subscriptionUrl: String = ""
)

object DeliveryGate {
    fun createReport(request: DeliveryRequest): DeliveryReport {
        require(request.panelUrl.startsWith("https://")) { "Panel URL must use HTTPS." }
        require(request.healthChecks.isNotEmpty() && request.healthChecks.all { it.success }) {
            "Every health check must pass before delivery."
        }
        require(request.subscriptionTest.success && request.subscriptionTest.deleted) {
            "Test subscription must pass and be deleted before delivery."
        }
        if (request.plan == PlanType.FREE) {
            require(request.panel == FreePlanPolicy.PANEL)
            require(request.inbounds.size == FreePlanPolicy.MAX_INBOUNDS)
            require(request.freeValidityDays in 1..FreePlanPolicy.VALIDITY_DAYS)
            require(request.subscriptionUrl.startsWith("https://")) {
                "Free delivery requires the verified seven-day subscription URL."
            }
        }
        return DeliveryReport(
            panel = request.panel,
            panelUrl = request.panelUrl,
            panelUsername = request.panelUsername,
            panelPassword = request.panelPassword,
            inbounds = request.inbounds,
            selectedPath = request.selectedPath,
            healthChecks = request.healthChecks,
            testUserDeleted = request.subscriptionTest.deleted,
            ready = true,
            subscriptionUrl = request.subscriptionUrl
        )
    }
}

object RecoveryAdvisor {
    fun action(problem: HealthProblem): String = when (problem) {
        HealthProblem.DNS -> "Verify A/AAAA records point to the server, then retry."
        HealthProblem.SSL -> "Reissue the certificate after DNS and port 80 checks."
        HealthProblem.FIREWALL -> "Reconcile required TCP/UDP rules and probe again."
        HealthProblem.SERVICE -> "Inspect service/container logs and restart safely."
        HealthProblem.INBOUND -> "Validate core configuration and inbound port ownership."
        HealthProblem.SUBSCRIPTION -> "Verify subscription prefix, token and HTTPS response."
        HealthProblem.RELAY -> "Verify WireGuard handshake and both tunnel endpoints."
        HealthProblem.UNKNOWN -> "Preserve logs and stop delivery for manual diagnosis."
    }
}
