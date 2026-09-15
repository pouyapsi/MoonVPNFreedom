package com.moonvpn.freedom.installer.panels.threexui

import com.moonvpn.freedom.provisioning.InboundChoice
import com.moonvpn.freedom.provisioning.PanelCapabilityMatrix
import com.moonvpn.freedom.provisioning.TunnelProtocol
import com.moonvpn.freedom.installer.PanelType

/** A small, panel-local contract between the Android selection UI and 3x-ui's API script. */
internal data class ThreeXUiProvisioningPlan(
    val inbounds: List<InboundChoice>
) {
    fun wireSpec(): String = inbounds.joinToString("\n") { choice ->
        "${choice.protocol.name}|${choice.port}"
    }

    companion object {
        fun create(requested: List<InboundChoice>): Result<ThreeXUiProvisioningPlan> = runCatching {
            require(requested.isNotEmpty()) { "Select at least one 3x-ui inbound." }
            val supported = PanelCapabilityMatrix.forPanel(PanelType.THREE_X_UI).protocols
            require(requested.all { it.protocol in supported }) {
                "One or more selected protocols are not supported by 3x-ui."
            }
            require(requested.all { it.port in 1024..65535 }) {
                "Every 3x-ui inbound port must be between 1024 and 65535."
            }
            require(requested.map(InboundChoice::protocol).distinct().size == requested.size) {
                "Each 3x-ui protocol can only be selected once."
            }
            require(requested.map(InboundChoice::port).distinct().size == requested.size) {
                "Every 3x-ui inbound must use a different port."
            }
            ThreeXUiProvisioningPlan(requested.toList())
        }
    }
}
