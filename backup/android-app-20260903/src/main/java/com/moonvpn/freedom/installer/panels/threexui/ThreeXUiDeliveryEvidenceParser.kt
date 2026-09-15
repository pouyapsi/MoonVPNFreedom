package com.moonvpn.freedom.installer.panels.threexui

import com.moonvpn.freedom.installer.PanelDeliveryEvidence
import com.moonvpn.freedom.provisioning.InboundChoice
import com.moonvpn.freedom.provisioning.TunnelProtocol

internal object ThreeXUiDeliveryEvidenceParser {
    private const val EVIDENCE_MARKER =
        "MOON_DELIVERY_EVIDENCE=host,subscription,endpoint,user_deleted"

    fun parse(output: String): PanelDeliveryEvidence? {
        if (output.lineSequence().none { it.trim() == EVIDENCE_MARKER }) return null
        val inbounds = output.lineSequence()
            .map(String::trim)
            .filter { it.startsWith("MOON_INBOUND=") }
            .mapNotNull { line ->
                val parts = line.substringAfter('=').split(':', limit = 2)
                val protocol = parts.getOrNull(0)?.let {
                    runCatching { TunnelProtocol.valueOf(it) }.getOrNull()
                }
                val port = parts.getOrNull(1)?.toIntOrNull()
                if (protocol != null && port != null && port in 1..65535) {
                    InboundChoice(protocol, port)
                } else null
            }
            .distinct()
            .toList()
        if (inbounds.isEmpty()) return null
        return PanelDeliveryEvidence(
            inbounds = inbounds,
            hostConfigured = true,
            subscriptionFetched = true,
            endpointReachable = true,
            testUserDeleted = true
        )
    }
}
