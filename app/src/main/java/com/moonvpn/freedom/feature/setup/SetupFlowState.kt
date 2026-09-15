package com.moonvpn.freedom.feature.setup

import com.moonvpn.freedom.data.license.PlanType
import com.moonvpn.freedom.installer.PanelType
import com.moonvpn.freedom.provisioning.InboundChoice
import com.moonvpn.freedom.provisioning.SecurePortAllocator
import com.moonvpn.freedom.provisioning.TunnelProtocol

enum class SetupMode {
    FRESH_INSTALL,
    MIGRATION
}

data class SetupFlowState(
    val plan: PlanType? = null,
    val mode: SetupMode? = null,
    val sourcePanel: PanelType? = null,
    val targetPanel: PanelType? = null,
    val inbounds: List<InboundChoice> = emptyList(),
    val automaticInbounds: Boolean = false
)

object SetupFlowRepository {
    private var state = SetupFlowState()

    fun current(): SetupFlowState = state

    fun startFreshInstall() {
        state = SetupFlowState(
            plan = PlanType.PLUS,
            mode = SetupMode.FRESH_INSTALL
        )
    }

    fun startFreeInstall() {
        // Iran free plan: one VLESS WebSocket/TLS inbound. Keep the Plus
        // recommendation list unchanged; this choice is intentionally free-only.
        val protocol = TunnelProtocol.VLESS_WEBSOCKET
        val port = SecurePortAllocator.allocate(1, emptySet()).single()
        state = SetupFlowState(
            plan = PlanType.FREE,
            mode = SetupMode.FRESH_INSTALL,
            targetPanel = PanelType.MARZBAN,
            inbounds = listOf(InboundChoice(protocol, port)),
            automaticInbounds = true
        )
    }

    fun startMigration() {
        state = SetupFlowState(
            plan = PlanType.PLUS,
            mode = SetupMode.MIGRATION
        )
    }

    fun selectTarget(panel: PanelType) {
        state = state.copy(targetPanel = panel)
    }

    fun selectInbounds(values: List<InboundChoice>, automatic: Boolean) {
        require(values.isNotEmpty()) { "At least one inbound is required." }
        require(values.map { it.port }.distinct().size == values.size) {
            "Inbound ports must be unique."
        }
        state = state.copy(inbounds = values, automaticInbounds = automatic)
    }

    fun selectMigration(source: PanelType, target: PanelType) {
        require(source != target) {
            "Source and target panels must be different."
        }
        state = state.copy(
            mode = SetupMode.MIGRATION,
            sourcePanel = source,
            targetPanel = target
        )
    }
}
