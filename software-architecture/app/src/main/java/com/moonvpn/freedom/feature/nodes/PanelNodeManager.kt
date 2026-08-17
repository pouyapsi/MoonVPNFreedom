package com.moonvpn.freedom.feature.nodes

import com.moonvpn.freedom.data.model.PanelNodeInfo
import com.moonvpn.freedom.data.model.ServerInfo

data class NodeSetupInput(
    val name: String,
    val address: String,
    val sshUsername: String,
    val sshPassword: String,
    val sshPort: String,
    val servicePort: String,
    val apiPort: String,
    val coreConfigId: String
)

object NodeSetupValidator {
    private val safeName = Regex("^[A-Za-z0-9][A-Za-z0-9 ._-]{1,48}[A-Za-z0-9]$")
    private val host = Regex(
        "^(?:[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?\\.)*[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?$"
    )

    fun errors(input: NodeSetupInput): List<String> = buildList {
        if (!safeName.matches(input.name.trim())) {
            add("Node name must contain 3-50 safe characters.")
        }
        if (!host.matches(input.address.trim())) {
            add("Enter a valid Node IP address or hostname.")
        }
        if (input.sshUsername.isBlank()) add("Node SSH username is required.")
        if (input.sshPassword.isBlank()) add("Node SSH password is required.")
        if (!validPort(input.sshPort)) add("Node SSH port must be between 1 and 65535.")
        if (!validPort(input.servicePort)) add("Node service port must be between 1 and 65535.")
        if (!validPort(input.apiPort)) add("Node API port must be between 1 and 65535.")
        if (
            validPort(input.servicePort) && validPort(input.apiPort) &&
            input.servicePort.toInt() == input.apiPort.toInt()
        ) {
            add("Node service and API ports must be different.")
        }
        if (input.coreConfigId.toIntOrNull()?.let { it > 0 } != true) {
            add("Core configuration ID must be a positive number.")
        }
    }

    private fun validPort(value: String): Boolean = value.toIntOrNull() in 1..65535
}

data class PanelNodeResult(
    val success: Boolean,
    val message: String,
    val details: String = "",
    val node: PanelNodeInfo? = null
)

interface PanelNodeManager {
    fun supports(panelName: String): Boolean
    suspend fun addNode(panelServer: ServerInfo, input: NodeSetupInput): PanelNodeResult
}

object PanelNodeManagerRegistry {
    private val managers: List<PanelNodeManager> = listOf(
        PasarguardNodeManager(),
        MarzbanNodeManager(),
        MarzneshinNodeManager(),
        ThreeXUiNodeManager()
    )

    fun forPanel(panelName: String): PanelNodeManager? =
        managers.firstOrNull { it.supports(panelName) }
}
