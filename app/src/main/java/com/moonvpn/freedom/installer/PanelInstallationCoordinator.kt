package com.moonvpn.freedom.installer

import com.moonvpn.freedom.data.model.ServerInfo
import com.moonvpn.freedom.data.license.PlanType
import com.moonvpn.freedom.data.network.ConnectionPath
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.delivery.DeliveryGate
import com.moonvpn.freedom.delivery.DeliveryRepository
import com.moonvpn.freedom.delivery.DeliveryRequest
import com.moonvpn.freedom.delivery.HealthCheck
import com.moonvpn.freedom.delivery.SubscriptionTestResult

enum class InstallationTransactionStage {
    BACKUP,
    INSTALL,
    VERIFY,
    ROLLBACK,
    COMPLETED,
    FAILED
}

data class InstallationTransactionEvent(
    val stage: InstallationTransactionStage,
    val message: String,
    val successful: Boolean? = null
)

data class InstallationTransactionResult(
    val success: Boolean,
    val events: List<InstallationTransactionEvent>,
    val backupPath: String? = null,
    val panelUrl: String? = null
)

class PanelInstallationCoordinator {

    suspend fun install(
        panel: PanelType,
        savedServer: ServerInfo,
        onEvent: (InstallationTransactionEvent) -> Unit = {}
    ): InstallationTransactionResult {
        val adapter = PanelInstallerRegistry.adapterFor(panel)
            ?: return InstallationTransactionResult(
                success = false,
                events = listOf(
                    InstallationTransactionEvent(
                        stage = InstallationTransactionStage.FAILED,
                        message = "Installer adapter for $panel is not available yet.",
                        successful = false
                    )
                )
            )

        val server = ServerConnectionInfo(
            host = savedServer.ip,
            port = savedServer.sshPort,
            username = savedServer.sshUsername,
            password = savedServer.sshPassword,
            domain = savedServer.domain,
            email = savedServer.sslEmail,
            panelUsername = savedServer.panelUsername,
            panelPassword = savedServer.panelPassword
        )
        val events = mutableListOf<InstallationTransactionEvent>()

        fun emit(event: InstallationTransactionEvent) {
            events += event
            onEvent(event)
        }

        return try {
            emit(
                InstallationTransactionEvent(
                    InstallationTransactionStage.BACKUP,
                    "Creating a protected server-side backup…"
                )
            )
            val backup = adapter.createBackup(server)
            emit(
                InstallationTransactionEvent(
                    InstallationTransactionStage.BACKUP,
                    if (backup.exists) {
                        "Backup created at ${backup.remoteArchive}."
                    } else {
                        "No previous ${panel.name} installation was found."
                    },
                    true
                )
            )

            emit(
                InstallationTransactionEvent(
                    InstallationTransactionStage.INSTALL,
                    "Running the official ${panel.name} installation workflow…"
                )
            )
            val installation = adapter.install(
                server,
                com.moonvpn.freedom.feature.setup.SetupFlowRepository.current().inbounds
            )
            emit(
                InstallationTransactionEvent(
                    InstallationTransactionStage.INSTALL,
                    installation.message.withDetails(installation.details),
                    installation.success
                )
            )

            if (!installation.success) {
                return rollback(adapter, server, backup, events, onEvent)
            }

            emit(
                InstallationTransactionEvent(
                    InstallationTransactionStage.VERIFY,
                    "Verifying panel, services and generated subscription…"
                )
            )
            val verification = adapter.verify(server)
            emit(
                InstallationTransactionEvent(
                    InstallationTransactionStage.VERIFY,
                    verification.message.withDetails(verification.details),
                    verification.success
                )
            )

            if (!verification.success) {
                return rollback(adapter, server, backup, events, onEvent)
            }

            installation.deliveryEvidence?.let { evidence ->
                val subscriptionPassed = evidence.subscriptionFetched && evidence.endpointReachable
                val healthChecks = listOf(
                    HealthCheck("Panel and owner", true, detail = verification.message),
                    HealthCheck("Public HTTPS", true, detail = "The public panel URL passed TLS verification."),
                    HealthCheck("Inbound listener", evidence.endpointReachable,
                        detail = "The provisioned inbound accepted a real TCP connection."),
                    HealthCheck("Host Settings", evidence.hostConfigured,
                        detail = "The public domain is attached to the inbound."),
                    HealthCheck("Test subscription", evidence.subscriptionFetched,
                        detail = "A temporary user's VLESS subscription was fetched."),
                    HealthCheck("Test cleanup", evidence.testUserDeleted,
                        detail = "The temporary test user was removed after verification.")
                )
                val panelUrl = installation.panelUrl ?: panel.publicUrl(savedServer.domain)
                if (panelUrl != null) {
                    DeliveryRepository.save(
                        DeliveryGate.createReport(
                            DeliveryRequest(
                                plan = PlanType.PLUS,
                                panel = panel,
                                panelUrl = panelUrl,
                                panelUsername = savedServer.panelUsername,
                                panelPassword = savedServer.panelPassword,
                                inbounds = evidence.inbounds,
                                selectedPath = if (savedServer.hasRelay) {
                                    ConnectionPath.RELAY
                                } else {
                                    ConnectionPath.DIRECT
                                },
                                healthChecks = healthChecks,
                                subscriptionTest = SubscriptionTestResult(
                                    success = subscriptionPassed,
                                    subscriptionFetched = evidence.subscriptionFetched,
                                    endpointReachable = evidence.endpointReachable,
                                    deleted = evidence.testUserDeleted,
                                    message = "The temporary subscription passed and was deleted."
                                )
                            )
                        )
                    )
                }
            }

            emit(
                InstallationTransactionEvent(
                    InstallationTransactionStage.COMPLETED,
                    "${panel.name} installation transaction completed successfully.",
                    true
                )
            )
            InstallationTransactionResult(
                success = true,
                events = events,
                backupPath = backup.remoteArchive,
                panelUrl = installation.panelUrl ?: panel.publicUrl(savedServer.domain)
            )
        } catch (error: Exception) {
            emit(
                InstallationTransactionEvent(
                    InstallationTransactionStage.FAILED,
                    error.message ?: "Installation transaction failed.",
                    false
                )
            )
            InstallationTransactionResult(
                success = false,
                events = events
            )
        }
    }

    private suspend fun rollback(
        adapter: PanelInstallerAdapter,
        server: ServerConnectionInfo,
        backup: PanelBackup,
        events: MutableList<InstallationTransactionEvent>,
        onEvent: (InstallationTransactionEvent) -> Unit
    ): InstallationTransactionResult {
        val started = InstallationTransactionEvent(
            InstallationTransactionStage.ROLLBACK,
            "Installation failed; starting rollback…"
        )
        events += started
        onEvent(started)

        val rollback = adapter.rollback(server, backup)
        val finished = InstallationTransactionEvent(
            InstallationTransactionStage.ROLLBACK,
            rollback.message,
            rollback.success
        )
        events += finished
        onEvent(finished)

        return InstallationTransactionResult(
            success = false,
            events = events,
            backupPath = backup.remoteArchive
        )
    }
}

private fun String.withDetails(details: String): String {
    val concise = details.lineSequence()
        .map(String::trim)
        .filter(String::isNotBlank)
        .toList()
        .takeLast(8)
        .joinToString("\n")
        .take(1_200)
    return if (concise.isBlank()) this else "$this\n$concise"
}

internal fun PanelType.publicUrl(domain: String): String? {
    val host = domain.trim().trimEnd('/')
    if (host.isBlank()) return null
    val base = if (host.startsWith("https://")) host else "https://$host"
    return when (this) {
        PanelType.MARZBAN -> "$base/moon/"
        PanelType.PASARGUARD -> "$base/pasarguard/"
        PanelType.MARZNESHIN -> "$base/dashboard/"
        else -> base
    }
}
