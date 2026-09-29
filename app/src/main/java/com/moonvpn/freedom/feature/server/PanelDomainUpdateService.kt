package com.moonvpn.freedom.feature.server

import com.moonvpn.freedom.data.model.ServerInfo
import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.network.SshCommandResult
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.installer.PanelType

internal class PanelDomainUpdateService(
    private val execute: suspend (ServerConnectionInfo, String) -> SshCommandResult = { server, script ->
        SshCommandExecutor().executeDetailedAsRoot(server, script, 600)
    }
) {
    suspend fun apply(
        panel: PanelType,
        server: ServerInfo,
        newDomain: String
    ): ServerSettingsApplyResult {
        if (server.hasRelay) {
            return ServerSettingsApplyResult(
                false,
                "Change the Relay domain from the Relay workflow so both tunnel endpoints remain consistent."
            )
        }
        if (panel != PanelType.THREE_X_UI) {
            return ServerSettingsApplyResult(
                false,
                "A rollback-protected domain updater is not available for ${panel.name} yet. " +
                    "The panel installer was not started and nothing was changed."
            )
        }
        val email = server.sslEmail.trim()
        if (!EMAIL_REGEX.matches(email)) {
            return ServerSettingsApplyResult(false, "A valid certificate email is required.")
        }
        val result = execute(
            server.toConnectionInfo(), ThreeXUiDomainUpdateScript.build(
                oldDomain = server.domain.trim().lowercase(),
                newDomain = newDomain,
                expectedAddress = server.ip.trim(),
                certificateEmail = email
            )
        )
        val messages = (result.stderr + "\n" + result.stdout).lineSequence()
            .filter { it.startsWith("MOON_DOMAIN_ERROR=") || it.startsWith("MOON_DOMAIN_ROLLBACK=") }
            .map { it.substringAfter('=') }
            .toList()
        if (!result.success || "MOON_DOMAIN_VERIFIED=$newDomain" !in result.stdout) {
            return ServerSettingsApplyResult(
                false,
                messages.joinToString("\n").ifBlank {
                    result.error ?: "The new domain could not be verified. Nothing was saved in the app."
                }
            )
        }
        return ServerSettingsApplyResult(
            true,
            "The 3x-ui domain, certificate and managed subscription hosts were updated and verified.",
            server.installedInbounds
        )
    }

    private fun ServerInfo.toConnectionInfo() = com.moonvpn.freedom.data.server.ServerConnectionInfo(
        host = ip,
        username = sshUsername,
        password = sshPassword,
        port = sshPort,
        domain = domain,
        email = sslEmail
    )

    private companion object {
        val EMAIL_REGEX = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+${'$'}")
    }
}
