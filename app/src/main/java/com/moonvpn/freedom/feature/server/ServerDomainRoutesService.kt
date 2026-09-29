package com.moonvpn.freedom.feature.server

import com.moonvpn.freedom.data.model.ServerInfo
import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.installer.PanelType

internal data class ServerDomainRoutesResult(
    val success: Boolean,
    val message: String,
    val topology: ServerDomainTopology? = null
)

internal class ServerDomainRoutesService(
    private val executor: SshCommandExecutor = SshCommandExecutor()
) {
    suspend fun apply(
        server: ServerInfo,
        directDomains: Collection<String>,
        relayDomains: Collection<String>
    ): ServerDomainRoutesResult {
        val topology = ServerDomainTopologyPlanner.create(
            server, directDomains, relayDomains
        ).getOrElse {
            return ServerDomainRoutesResult(false, it.message ?: "Domain routes are invalid.")
        }
        val panel = runCatching { PanelType.valueOf(server.panelName) }.getOrNull()
        if (panel != PanelType.THREE_X_UI) {
            return ServerDomainRoutesResult(
                false,
                "Additional direct and Relay domains are currently supported for 3x-ui only."
            )
        }
        val result = executor.executeDetailedAsRoot(
            server.toConnectionInfo(),
            ThreeXUiDomainRoutesScript.build(topology),
            timeoutSeconds = 300
        )
        return if (result.success && "MOON_DOMAIN_ROUTES_VERIFIED=1" in result.stdout) {
            ServerDomainRoutesResult(
                true,
                "Direct and Relay domain routes were applied and verified.",
                topology
            )
        } else {
            ServerDomainRoutesResult(
                false,
                result.error ?: result.stderr.ifBlank {
                    "3x-ui did not verify the requested domain routes. Previous settings were restored."
                }
            )
        }
    }

    private fun ServerInfo.toConnectionInfo() = ServerConnectionInfo(
        host = ip,
        port = sshPort,
        username = sshUsername,
        password = sshPassword,
        domain = domain,
        email = sslEmail,
        panelUsername = panelUsername,
        panelPassword = panelPassword,
        directDomain = directDomain,
        hasRelay = hasRelay
    )
}
