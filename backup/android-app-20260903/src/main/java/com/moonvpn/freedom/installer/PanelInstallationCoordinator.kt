package com.moonvpn.freedom.installer

import com.moonvpn.freedom.data.license.PlanType
import com.moonvpn.freedom.data.license.LicenseRepository
import com.moonvpn.freedom.data.model.ServerInfo
import com.moonvpn.freedom.data.network.ConnectionPath
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.delivery.DeliveryGate
import com.moonvpn.freedom.delivery.DeliveryRepository
import com.moonvpn.freedom.delivery.DeliveryRequest
import com.moonvpn.freedom.delivery.HealthCheck
import com.moonvpn.freedom.delivery.SubscriptionTestResult
import com.moonvpn.freedom.feature.setup.SetupFlowRepository
import com.moonvpn.freedom.feature.setup.SetupMode
import com.moonvpn.freedom.migration.BackupInspection
import com.moonvpn.freedom.migration.BackupKind
import com.moonvpn.freedom.migration.MigrationEngine
import com.moonvpn.freedom.migration.MigrationRepository
import com.moonvpn.freedom.migration.SelectedBackup
import com.moonvpn.freedom.provisioning.FreeProvisioningRequest
import com.moonvpn.freedom.provisioning.FreeProvisioningResult
import com.moonvpn.freedom.provisioning.FreeProvisioningService
import com.moonvpn.freedom.provisioning.InboundChoice
import com.moonvpn.freedom.provisioning.MarzbanPostInstallPlanFactory
import com.moonvpn.freedom.provisioning.ProvisioningCapabilities
import com.moonvpn.freedom.provisioning.ProvisioningCapability
import com.moonvpn.freedom.provisioning.TunnelProtocol
import java.util.UUID

enum class InstallationTransactionStage {
    BACKUP,
    INSTALL,
    MIGRATE,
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
    val panelUrl: String? = null,
    val canResume: Boolean = false,
    val resumePhase: InstallationResumePhase? = null
)

class PanelInstallationCoordinator {

    suspend fun install(
        panel: PanelType,
        savedServer: ServerInfo,
        resume: Boolean = false,
        onEvent: (InstallationTransactionEvent) -> Unit = {}
    ): InstallationTransactionResult {
        val adapter = PanelInstallerRegistry.adapterFor(panel)
            ?: return InstallationTransactionResult(
                success = false,
                events = listOf(
                    InstallationTransactionEvent(
                        InstallationTransactionStage.FAILED,
                        "Installer adapter for $panel is not available yet.",
                        false
                    )
                )
            )
        val effectiveSavedServer = savedServer.withPanelSafeCredentials(panel)
        val server = effectiveSavedServer.toConnectionInfo()
        val events = mutableListOf<InstallationTransactionEvent>()

        fun emit(event: InstallationTransactionEvent) {
            events += event
            onEvent(event)
        }

        // A checkpoint is panel-scoped.  Even if a stale UI sends resume=true,
        // never resume commands prepared for another panel.
        InstallationCheckpointRepository.discardIfOwnedByDifferentPanel(panel)
        val previous = InstallationCheckpointRepository.currentFor(panel)
            ?.takeIf { resume }
        if (!resume) InstallationCheckpointRepository.clear()

        val setupFlow = SetupFlowRepository.current()
        val requestedPlan = setupFlow.plan
            ?: if (LicenseRepository.isPlus()) PlanType.PLUS else PlanType.FREE
        val selectedInbounds = (previous?.inbounds ?: setupFlow.inbounds)
            .enforceFreeInboundProtocol(requestedPlan)
        val isMigration = setupFlow.mode == SetupMode.MIGRATION
        val migrationSource = setupFlow.sourcePanel
        val selectedMigrationBackup = MigrationRepository.current()
            ?: previous?.backupPath?.let { path ->
                SelectedBackup(
                    contentUri = "",
                    inspection = BackupInspection(
                        fileName = path.substringAfterLast('/'),
                        sizeBytes = -1,
                        kind = if (path.endsWith(".sqlite3")) BackupKind.SQLITE else BackupKind.TAR_GZIP,
                        detectedPanel = migrationSource,
                        valid = true,
                        message = "Saved migration backup"
                    ),
                    remotePath = path
                )
            }
        if (requestedPlan == PlanType.PLUS && !LicenseRepository.isPlus()) {
            return InstallationTransactionResult(
                success = false,
                events = listOf(
                    InstallationTransactionEvent(
                        InstallationTransactionStage.FAILED,
                        "This installation was prepared for Plus, but the Plus account is not active.",
                        false
                    )
                )
            )
        }
        var activePhase = previous?.phase ?: InstallationResumePhase.BACKUP
        var backup = PanelBackup(
            previous?.backupPath ?: selectedMigrationBackup?.remotePath.takeIf { isMigration }
        )
        var panelUrl = previous?.panelUrl ?: panel.publicUrl(effectiveSavedServer.domain)
        var installationEvidence: PanelDeliveryEvidence? = null
        var deliveryPanelUsername = effectiveSavedServer.panelUsername
        var deliveryPanelPassword = effectiveSavedServer.panelPassword

        fun saveCheckpoint() {
            InstallationCheckpointRepository.save(
                InstallationCheckpoint(
                    panel = panel,
                    phase = activePhase,
                    backupPath = backup.remoteArchive,
                    panelUrl = panelUrl,
                    inbounds = selectedInbounds
                )
            )
        }

        fun recoverableFailure(): InstallationTransactionResult {
            saveCheckpoint()
            emit(
                InstallationTransactionEvent(
                    InstallationTransactionStage.FAILED,
                    "The completed server stages were kept. Check the connection, then continue " +
                        "from the saved ${activePhase.name.lowercase()} step.",
                    false
                )
            )
            return InstallationTransactionResult(
                success = false,
                events = events,
                backupPath = backup.remoteArchive,
                panelUrl = panelUrl,
                canResume = true,
                resumePhase = activePhase
            )
        }

        return try {
            if (previous != null) {
                emit(
                    InstallationTransactionEvent(
                        activePhase.toTransactionStage(),
                        "Resuming ${panel.name} from the saved ${activePhase.name.lowercase()} checkpoint…",
                        true
                    )
                )
            } else {
                saveCheckpoint()
            }

            if (activePhase == InstallationResumePhase.BACKUP) {
                emit(InstallationTransactionEvent(
                    InstallationTransactionStage.BACKUP,
                    "Creating a protected server-side backup…"
                ))
                backup = if (isMigration) {
                    val sourceBackup = selectedMigrationBackup?.remotePath
                        ?: error("A server-side source backup is required before migration.")
                    PanelBackup(sourceBackup)
                } else {
                    adapter.createBackup(server)
                }
                emit(InstallationTransactionEvent(
                    InstallationTransactionStage.BACKUP,
                    if (backup.exists && isMigration) "Source migration backup is protected at ${backup.remoteArchive}."
                    else if (backup.exists) "Backup created at ${backup.remoteArchive}."
                    else "No previous ${panel.name} installation was found.",
                    true
                ))
                activePhase = InstallationResumePhase.INSTALL
                saveCheckpoint()
            }

            if (activePhase == InstallationResumePhase.INSTALL) {
                emit(InstallationTransactionEvent(
                    InstallationTransactionStage.INSTALL,
                    "Running the resumable ${panel.name} installation workflow…"
                ))
                val installation = adapter.install(server, selectedInbounds)
                emit(InstallationTransactionEvent(
                    InstallationTransactionStage.INSTALL,
                    installation.message.withDetails(installation.details),
                    installation.success
                ))
                if (!installation.success) return recoverableFailure()

                installationEvidence = installation.deliveryEvidence
                panelUrl = installation.panelUrl ?: panelUrl
                deliveryPanelUsername = installation.panelUsername ?: deliveryPanelUsername
                deliveryPanelPassword = installation.panelPassword ?: deliveryPanelPassword
                activePhase = if (isMigration) InstallationResumePhase.MIGRATE
                else InstallationResumePhase.VERIFY
                saveCheckpoint()
            }

            if (activePhase == InstallationResumePhase.MIGRATE) {
                val source = migrationSource
                    ?: error("The migration source panel is missing.")
                val migrationBackup = selectedMigrationBackup
                    ?: error("The selected migration backup is missing.")
                emit(InstallationTransactionEvent(
                    InstallationTransactionStage.MIGRATE,
                    "Importing the validated ${source.name} backup into ${panel.name}…"
                ))
                val migration = MigrationEngine().migrate(
                    source = source,
                    target = panel,
                    server = server,
                    backup = migrationBackup
                )
                emit(InstallationTransactionEvent(
                    InstallationTransactionStage.MIGRATE,
                    migration.message.withDetails(migration.details),
                    migration.success
                ))
                if (!migration.success) return recoverableFailure()

                // A database migration keeps the imported users and legacy
                // inbounds. Reconcile only Moon-managed target settings so the
                // requested owner, Node, Hosts and delivery evidence are fresh.
                val reconciliation = adapter.install(server, selectedInbounds)
                emit(InstallationTransactionEvent(
                    InstallationTransactionStage.MIGRATE,
                    reconciliation.message.withDetails(reconciliation.details),
                    reconciliation.success
                ))
                if (!reconciliation.success) return recoverableFailure()
                installationEvidence = reconciliation.deliveryEvidence
                panelUrl = reconciliation.panelUrl ?: panelUrl
                activePhase = InstallationResumePhase.VERIFY
                saveCheckpoint()
            }

            emit(InstallationTransactionEvent(
                InstallationTransactionStage.VERIFY,
                "Verifying panel, services and generated subscription…"
            ))
            val verification = adapter.verify(server, selectedInbounds)
            panelUrl = verification.panelUrl ?: panelUrl
            deliveryPanelUsername = verification.panelUsername ?: deliveryPanelUsername
            deliveryPanelPassword = verification.panelPassword ?: deliveryPanelPassword
            emit(InstallationTransactionEvent(
                InstallationTransactionStage.VERIFY,
                verification.message.withDetails(verification.details),
                verification.success
            ))
            if (!verification.success) return recoverableFailure()

            val evidence = installationEvidence ?: verification.deliveryEvidence
            if (requestedPlan == PlanType.FREE && evidence == null) {
                error("The verified Marzban inbound is missing; the seven-day subscription was not created.")
            }
            evidence?.let {
                val freeSubscriptionUrl = if (requestedPlan == PlanType.FREE) {
                    provisionFreeSubscription(server, effectiveSavedServer, it.inbounds)
                } else {
                    ""
                }
                saveDeliveryReport(
                    panel = panel,
                    savedServer = effectiveSavedServer,
                    panelUrl = panelUrl,
                    panelUsername = deliveryPanelUsername,
                    panelPassword = deliveryPanelPassword,
                    verification = verification,
                    evidence = it,
                    plan = requestedPlan,
                    subscriptionUrl = freeSubscriptionUrl
                )
            }

            emit(InstallationTransactionEvent(
                InstallationTransactionStage.COMPLETED,
                "${panel.name} installation transaction completed successfully.",
                true
            ))
            InstallationCheckpointRepository.clear()
            if (isMigration) MigrationRepository.clear()
            InstallationTransactionResult(
                success = true,
                events = events,
                backupPath = backup.remoteArchive,
                panelUrl = panelUrl
            )
        } catch (error: Exception) {
            emit(InstallationTransactionEvent(
                InstallationTransactionStage.FAILED,
                error.message ?: "Installation transaction failed.",
                false
            ))
            recoverableFailure()
        }
    }

    private fun saveDeliveryReport(
        panel: PanelType,
        savedServer: ServerInfo,
        panelUrl: String?,
        panelUsername: String,
        panelPassword: String,
        verification: PanelOperationResult,
        evidence: PanelDeliveryEvidence,
        plan: PlanType,
        subscriptionUrl: String
    ) {
        if (panelUrl == null) return
        val subscriptionPassed = evidence.subscriptionFetched && evidence.endpointReachable
        val healthChecks = if (panel == PanelType.HIDDIFY) {
            listOf(
                HealthCheck("Panel service", true, detail = verification.message),
                HealthCheck("Public HTTPS", true, detail = "The public administrator URL returned a healthy HTTPS response."),
                HealthCheck("Admin dashboard", evidence.endpointReachable,
                    detail = "The Hiddify administrator dashboard was reachable."),
                HealthCheck("Host/domain", evidence.hostConfigured,
                    detail = "The delivered Hiddify dashboard URL is based on the verified public host."),
                HealthCheck("Disposable test user", evidence.testUserDeleted,
                    detail = "Hiddify admin delivery did not require creating a temporary test user.")
            )
        } else {
            listOf(
                HealthCheck("Panel and owner", true, detail = verification.message),
                HealthCheck("Public HTTPS", true, detail = "The public panel URL passed TLS verification."),
                HealthCheck("Inbound listeners", evidence.endpointReachable,
                    detail = "Every selected inbound listener was verified."),
                HealthCheck("Host Settings", evidence.hostConfigured,
                    detail = "Each selected inbound has public Host Settings."),
                HealthCheck("Test subscription", evidence.subscriptionFetched,
                    detail = "The temporary subscription contained the selected protocols."),
                HealthCheck("Test cleanup", evidence.testUserDeleted,
                    detail = "The temporary user was removed after verification.")
            )
        }
        DeliveryRepository.save(
            DeliveryGate.createReport(
                DeliveryRequest(
                    plan = plan,
                    panel = panel,
                    panelUrl = panelUrl,
                    panelUsername = panelUsername,
                    panelPassword = panelPassword,
                    inbounds = evidence.inbounds,
                    selectedPath = if (savedServer.hasRelay) ConnectionPath.RELAY else ConnectionPath.DIRECT,
                    healthChecks = healthChecks,
                    subscriptionTest = SubscriptionTestResult(
                        success = subscriptionPassed,
                        subscriptionFetched = evidence.subscriptionFetched,
                        endpointReachable = evidence.endpointReachable,
                        deleted = evidence.testUserDeleted,
                        message = if (panel == PanelType.HIDDIFY) {
                            "The Hiddify administrator dashboard passed verification; no temporary client was created."
                        } else {
                            "The temporary subscription passed and was deleted."
                        }
                    ),
                    freeValidityDays = if (plan == PlanType.FREE) 7 else null,
                    subscriptionUrl = subscriptionUrl
                )
            )
        )
    }

    private suspend fun provisionFreeSubscription(
        server: ServerConnectionInfo,
        savedServer: ServerInfo,
        inbounds: List<InboundChoice>
    ): String {
        val inbound = inbounds.singleOrNull()
            ?: error("Free Marzban delivery requires exactly one inbound.")
        val (protocol, tag) = inbound.marzbanFreeBinding()
        val request = FreeProvisioningRequest.create(
            username = "moon_free_${UUID.randomUUID().toString().replace("-", "").take(12)}",
            protocol = protocol,
            inboundTag = tag,
            host = savedServer.domain
        )
        return when (val result = FreeProvisioningService().provision(
            server = server,
            request = request,
            capabilities = ProvisioningCapabilities(ProvisioningCapability.entries.toSet())
        )) {
            is FreeProvisioningResult.Provisioned -> result.user.subscriptionUrl
            is FreeProvisioningResult.Blocked -> error(result.reason)
            is FreeProvisioningResult.Ready -> error("The seven-day Marzban user was not provisioned.")
        }
    }
}

private fun InboundChoice.marzbanFreeBinding(): Pair<String, String> = when (protocol) {
    TunnelProtocol.VLESS_REALITY -> "vless" to "MOON_VLESS_REALITY"
    TunnelProtocol.VLESS_WEBSOCKET -> "vless" to "MOON_VLESS_WEBSOCKET"
    TunnelProtocol.VLESS_XHTTP -> "vless" to "MOON_VLESS_XHTTP"
    TunnelProtocol.VLESS_GRPC -> "vless" to "MOON_VLESS_GRPC"
    TunnelProtocol.VMESS_WEBSOCKET -> "vmess" to "MOON_VMESS_WEBSOCKET"
    TunnelProtocol.TROJAN_TLS -> "trojan" to "MOON_TROJAN_TLS"
    TunnelProtocol.SHADOWSOCKS_2022 -> "shadowsocks" to "MOON_SHADOWSOCKS_2022"
    else -> error("The selected inbound is not supported by the free Marzban subscription.")
}

private fun List<InboundChoice>.enforceFreeInboundProtocol(plan: PlanType): List<InboundChoice> {
    if (plan != PlanType.FREE || size != 1) return this
    val inbound = single()
    if (inbound.protocol == TunnelProtocol.VLESS_WEBSOCKET) return this
    return listOf(inbound.copy(protocol = TunnelProtocol.VLESS_WEBSOCKET))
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
      marzbanTelegramChatId = marzbanTelegramChatId,
      marzbanTelegramBotToken = marzbanTelegramBotToken,
      directDomain = directDomain,
      hasRelay = hasRelay
  )

private fun ServerInfo.withPanelSafeCredentials(panel: PanelType): ServerInfo {
    if (panel != PanelType.MARZBAN || panelUsername.isBlank()) return this
    val safeUsername = MarzbanPostInstallPlanFactory.normalizeAdminUsername(panelUsername)
    return if (safeUsername == panelUsername) this else copy(panelUsername = safeUsername)
}

private fun InstallationResumePhase.toTransactionStage() = when (this) {
    InstallationResumePhase.BACKUP -> InstallationTransactionStage.BACKUP
    InstallationResumePhase.INSTALL -> InstallationTransactionStage.INSTALL
    InstallationResumePhase.MIGRATE -> InstallationTransactionStage.MIGRATE
    InstallationResumePhase.VERIFY -> InstallationTransactionStage.VERIFY
}

private fun String.withDetails(details: String): String {
    val concise = details.lineSequence()
        .map(String::trim)
        .filter(String::isNotBlank)
        .toList()
        .takeLast(12)
        .joinToString("\n")
        .take(2_000)
    return if (concise.isBlank()) this else "$this\n$concise"
}

internal fun PanelType.publicUrl(domain: String): String? {
    val host = domain.trim().trimEnd('/')
    if (host.isBlank()) return null
    val base = if (host.startsWith("https://")) host else "https://$host"
    return when (this) {
        PanelType.MARZBAN -> "$base/dashboard/"
        PanelType.PASARGUARD -> "$base/pasarguard/"
        PanelType.MARZNESHIN -> "$base/dashboard/"
        else -> base
    }
}
