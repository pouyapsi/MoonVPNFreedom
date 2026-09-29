package com.moonvpn.freedom.feature.server

import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.network.SshCommandResult
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.installer.panels.threexui.ThreeXUiDeliveryEvidenceParser
import com.moonvpn.freedom.installer.panels.threexui.ThreeXUiProvisioningPlan
import com.moonvpn.freedom.installer.threeXUiMainAddress
import com.moonvpn.freedom.provisioning.InboundChoice

/** Edits an existing panel without entering its installation workflow. */
internal class ThreeXUiSettingsUpdater(
    private val execute: suspend (ServerConnectionInfo, String) -> SshCommandResult = { server, script ->
        SshCommandExecutor().executeDetailedAsRoot(server, script, 600)
    }
) {
    suspend fun apply(server: ServerConnectionInfo, requested: List<InboundChoice>): ServerSettingsApplyResult {
        val plan = ThreeXUiProvisioningPlan.create(requested).getOrElse {
            return ServerSettingsApplyResult(false, it.message ?: "Invalid inbound selection.")
        }
        val domain = server.domain?.trim().orEmpty()
        val result = execute(server, ThreeXUiSettingsScripts.apply(
            domain, threeXUiMainAddress(server, domain), plan.wireSpec(), server.hasRelay
        ))
        val evidence = ThreeXUiDeliveryEvidenceParser.parse(result.stdout)
        val complete = evidence != null && evidence.inbounds.toSet() == requested.toSet()
        if (!result.success || !complete) {
            val detail = (result.stderr + "\n" + result.stdout).lineSequence()
                .filter { it.startsWith("MOON_SETTINGS_ERROR=") || it.startsWith("MOON_SETTINGS_ROLLBACK=") }
                .map { it.substringAfter('=') }.joinToString("\n")
            return ServerSettingsApplyResult(false, detail.ifBlank {
                result.error ?: "3x-ui did not verify every selected inbound. The saved selection was not changed."
            })
        }
        return ServerSettingsApplyResult(
            true, "3x-ui inbound settings were applied and verified.",
            evidence!!.inbounds.map { "${it.protocol.name}:${it.port}" }
        )
    }
}
