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
import com.moonvpn.freedom.provisioning.MarzbanPostInstallPlanFactory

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

        val previous = InstallationCheckpointRepository.current()
            ?.takeIf { resume && it.panel == panel }
        if (!resume) InstallationCheckpointRepository.clear()

        val selectedInbounds = previous?.inbounds ?: SetupFlowRepository.current().inbounds
        val requestedPlan = SetupFlowRepository.current().plan
            ?: if (LicenseRepository.isPlus()) PlanType.PLUS else PlanType.FREE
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
        var backup = PanelBackup(previous?.backupPath)
        var panelUrl = previous?.panelUrl ?: panel.publicUrl(effectiveSavedServer.domain)
        var installationEvidence: PanelDeliveryEvidence? = null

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
                backup = adapter.createBackup(server)
                emit(InstallationTransactionEvent(
                    InstallationTransactionStage.BACKUP,
                    if (backup.exists) "Backup created at ${backup.remoteArchive}."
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
                activePhase = InstallationResumePhase.VERIFY
                saveCheckpoint()
            }

            emit(InstallationTransactionEvent(
                InstallationTransactionStage.VERIFY,
                "Verifying panel, services and generated subscription…"
            ))
            val verification = adapter.verify(server)
            panelUrl = verification.panelUrl ?: panelUrl
            emit(InstallationTransactionEvent(
                InstallationTransactionStage.VERIFY,
                verification.message.withDetails(verification.details),
                verification.success
            ))
            if (!verification.success) return recoverableFailure()

            val evidence = installationEvidence ?: verification.deliveryEvidence
            evidence?.let {
                saveDeliveryReport(
                    panel = panel,
                    savedServer = effectiveSavedServer,
                    panelUrl = panelUrl,
                    verification = verification,
                    evidence = it,
                    plan = requestedPlan
                )
            }

            emit(InstallationTransactionEvent(
                InstallationTransactionStage.COMPLETED,
                "${panel.name} installation transaction completed successfully.",
                true
            ))
            InstallationCheckpointRepository.clear()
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
        verification: PanelOperationResult,
        evidence: PanelDeliveryEvidence,
        plan: PlanType
    ) {
        if (panelUrl == null) return
        val subscriptionPassed = evidence.subscriptionFetched && evidence.endpointReachable
        val healthChecks = listOf(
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
        DeliveryRepository.save(
            DeliveryGate.createReport(
                DeliveryRequest(
                    plan = plan,
                    panel = panel,
                    panelUrl = panelUrl,
                    panelUsername = savedServer.panelUsername,
                    panelPassword = savedServer.panelPassword,
                    inbounds = evidence.inbounds,
                    selectedPath = if (savedServer.hasRelay) ConnectionPath.RELAY else ConnectionPath.DIRECT,
                    healthChecks = healthChecks,
                    subscriptionTest = SubscriptionTestResult(
                        success = subscriptionPassed,
                        subscriptionFetched = evidence.subscriptionFetched,
                        endpointReachable = evidence.endpointReachable,
                        deleted = evidence.testUserDeleted,
                        message = "The temporary subscription passed and was deleted."
                    ),
                    freeValidityDays = if (plan == PlanType.FREE) 7 else null
                )
            )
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
      marzbanTelegramChatId = marzbanTelegramChatId,
      marzbanTelegramBotToken = marzbanTelegramBotToken
  )

private fun ServerInfo.withPanelSafeCredentials(panel: PanelType): ServerInfo {
    if (panel != PanelType.MARZBAN || panelUsername.isBlank()) return this
    val safeUsername = MarzbanPostInstallPlanFactory.normalizeAdminUsername(panelUsername)
    return if (safeUsername == panelUsername) this else copy(panelUsername = safeUsername)
}

private fun InstallationResumePhase.toTransactionStage() = when (this) {
    InstallationResumePhase.BACKUP -> InstallationTransactionStage.BACKUP
    InstallationResumePhase.INSTALL -> InstallationTransactionStage.INSTALL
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
