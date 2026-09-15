package com.moonvpn.freedom.delivery

import com.moonvpn.freedom.data.network.ConnectionPath
import com.moonvpn.freedom.installer.PanelType
import com.moonvpn.freedom.provisioning.InboundChoice

enum class HealthProblem { DNS, SSL, FIREWALL, SERVICE, INBOUND, SUBSCRIPTION, RELAY, UNKNOWN }

data class HealthCheck(
    val name: String,
    val success: Boolean,
    val problem: HealthProblem? = null,
    val detail: String = ""
)

data class DeliveryReport(
    val panel: PanelType,
    val panelUrl: String,
    val panelUsername: String,
    val panelPassword: String,
    val inbounds: List<InboundChoice>,
    val selectedPath: ConnectionPath,
    val healthChecks: List<HealthCheck>,
    val testUserDeleted: Boolean,
    val ready: Boolean,
    val subscriptionUrl: String = ""
)

object DeliveryRepository {
    private var report: DeliveryReport? = null
    fun current(): DeliveryReport? = report
    fun save(value: DeliveryReport) { report = value }
    fun clear() { report = null }
}

object HealthProblemClassifier {
    fun classify(message: String): HealthProblem {
        val text = message.lowercase()
        return when {
            "resolve" in text || "dns" in text -> HealthProblem.DNS
            "certificate" in text || "ssl" in text || "tls" in text -> HealthProblem.SSL
            "refused" in text || "firewall" in text || "timeout" in text -> HealthProblem.FIREWALL
            "service" in text || "container" in text -> HealthProblem.SERVICE
            "inbound" in text -> HealthProblem.INBOUND
            "subscription" in text -> HealthProblem.SUBSCRIPTION
            "relay" in text || "wireguard" in text -> HealthProblem.RELAY
            else -> HealthProblem.UNKNOWN
        }
    }
}
