package com.moonvpn.freedom.installer

import android.util.Base64
import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.installer.panels.threexui.ThreeXUiInspection
import com.moonvpn.freedom.installer.panels.threexui.ThreeXUiDeliveryEvidenceParser
import com.moonvpn.freedom.installer.panels.threexui.ThreeXUiPreflightPolicy
import com.moonvpn.freedom.installer.panels.threexui.ThreeXUiProvisioningPlan
import com.moonvpn.freedom.installer.panels.threexui.ThreeXUiRemoteScripts
import com.moonvpn.freedom.provisioning.InboundChoice
import java.nio.charset.StandardCharsets

internal fun threeXUiMainAddress(server: ServerConnectionInfo, domain: String): String {
    val directAddress = server.directDomain
        ?.trim()
        ?.lowercase()
        ?.trimEnd('.')
        ?.takeIf(String::isNotEmpty)
    return if (server.hasRelay) {
        directAddress ?: server.host.trim()
    } else {
        directAddress ?: domain
    }
}

class ThreeXUiInstallerAdapter(
    private val executor: SshCommandExecutor = SshCommandExecutor()
) : PanelInstallerAdapter {
    override val panel = PanelType.THREE_X_UI

    override suspend fun createBackup(server: ServerConnectionInfo): PanelBackup {
        val result = executor.executeDetailedAsRoot(server, ThreeXUiRemoteScripts.createBackup, 300)
        check(result.success) {
            listOfNotNull(result.error, result.stderr.ifBlank { null }, result.stdout.ifBlank { null })
                .joinToString("\n")
                .ifBlank { "Could not create the 3x-ui backup." }
        }
        val path = result.stdout.lineSequence().map(String::trim)
            .lastOrNull { it == "NONE" || it.startsWith("/var/backups/moonvpn/3x-ui-") }
        return PanelBackup(path?.takeUnless { it == "NONE" })
    }

    override suspend fun install(server: ServerConnectionInfo): PanelOperationResult =
        PanelOperationResult(false, "Select at least one 3x-ui inbound before installation.")

    override suspend fun install(
        server: ServerConnectionInfo,
        requestedInbounds: List<InboundChoice>
    ): PanelOperationResult {
        val plan = ThreeXUiProvisioningPlan.create(requestedInbounds).getOrElse { error ->
            return PanelOperationResult(false, error.message ?: "The 3x-ui inbound selection is invalid.")
        }
        val domain = server.domain?.trim()?.lowercase()?.takeIf(String::isNotEmpty)
            ?: return PanelOperationResult(false, "3x-ui requires a domain so TLS and client hosts can be configured.")
        val mainAddress = threeXUiMainAddress(server, domain)
        val username = server.panelUsername?.trim()?.takeIf(String::isNotEmpty)
            ?: return PanelOperationResult(false, "A panel username is required.")
        val password = server.panelPassword?.takeIf { it.length >= 10 }
            ?: return PanelOperationResult(false, "3x-ui requires a panel password of at least 10 characters.")

        val inspectionResult = executor.executeDetailedAsRoot(server, ThreeXUiRemoteScripts.inspect)
        if (!inspectionResult.success) {
            return PanelOperationResult(
                false,
                "3x-ui preflight failed.",
                inspectionResult.error ?: inspectionResult.stderr
            )
        }
        val inspection = ThreeXUiInspection.parse(inspectionResult.stdout)
            ?: return PanelOperationResult(false, "3x-ui preflight returned no valid result.")
        val reason = ThreeXUiPreflightPolicy.validate(
            inspection.os,
            inspection.memoryKiB,
            inspection.diskKiB,
            inspection.existingXUi,
            inspection.ownedByMoonVpn
        )
        if (reason != null) return PanelOperationResult(false, reason)

        val email = server.email?.trim()?.takeIf { it.contains("@") } ?: "admin@$domain"
        val result = executor.executeDetailedAsRoot(
            server,
            ThreeXUiRemoteScripts.install(
                user64 = encode(username),
                pass64 = encode(password),
                host64 = encode(domain),
                email64 = encode(email),
                spec64 = encode(plan.wireSpec()),
                mainAddress64 = encode(mainAddress),
                relayEnabled = server.hasRelay
            ),
            1_260
        )
        val url = marker(result.stdout, "MOON_PANEL_URL=")
        return PanelOperationResult(
            success = result.success,
            message = if (result.success) {
                if (server.hasRelay) {
                    "3x-ui was installed or safely resumed; every selected inbound and its Relay/Main models were verified."
                } else {
                    "3x-ui was installed or safely resumed; every selected inbound and its Main model was verified."
                }
            } else {
                "3x-ui installation or verification failed. The MoonGate-owned partial installation was kept for Resume."
            },
            details = result.error ?: result.stderr,
            panelUrl = url,
            deliveryEvidence = ThreeXUiDeliveryEvidenceParser.parse(result.stdout)
                .takeIf { result.success }
        )
    }

    override suspend fun verify(server: ServerConnectionInfo): PanelOperationResult {
        val result = executor.executeDetailedAsRoot(server, ThreeXUiRemoteScripts.verify, 180)
        return PanelOperationResult(
            success = result.success,
            message = if (result.success) {
                "3x-ui service, TLS panel, API, Host and disposable test client were verified."
            } else {
                "3x-ui verification failed. Resume can safely retry the saved verification step."
            },
            details = result.error ?: result.stderr,
            panelUrl = marker(result.stdout, "MOON_PANEL_URL="),
            deliveryEvidence = ThreeXUiDeliveryEvidenceParser.parse(result.stdout)
                .takeIf { result.success }
        )
    }

    override suspend fun verify(
        server: ServerConnectionInfo,
        requestedInbounds: List<InboundChoice>
    ): PanelOperationResult {
        val plan = ThreeXUiProvisioningPlan.create(requestedInbounds).getOrElse { error ->
            return PanelOperationResult(false, error.message ?: "The saved 3x-ui inbound selection is invalid.")
        }
        val domain = server.domain?.trim()?.lowercase()?.trimEnd('.')?.takeIf(String::isNotEmpty)
            ?: return PanelOperationResult(false, "3x-ui requires a domain for verification.")
        val mainAddress = threeXUiMainAddress(server, domain)
        val result = executor.executeDetailedAsRoot(
            server,
            ThreeXUiRemoteScripts.verifySelected(
                host64 = encode(domain),
                mainAddress64 = encode(mainAddress),
                spec64 = encode(plan.wireSpec()),
                relayEnabled = server.hasRelay
            ),
            300
        )
        return PanelOperationResult(
            success = result.success,
            message = if (result.success) {
                if (server.hasRelay) {
                    "Every selected 3x-ui inbound, both Relay/Main models, listeners and disposable test client were verified."
                } else {
                    "Every selected 3x-ui inbound, its Main model, listeners and disposable test client were verified."
                }
            } else {
                "3x-ui multi-inbound verification failed. Resume can safely retry the saved selection."
            },
            details = result.error ?: result.stderr,
            panelUrl = marker(result.stdout, "MOON_PANEL_URL="),
            deliveryEvidence = ThreeXUiDeliveryEvidenceParser.parse(result.stdout)
                .takeIf { result.success }
        )
    }

    override suspend fun rollback(server: ServerConnectionInfo, backup: PanelBackup): PanelOperationResult {
        val archive = backup.remoteArchive
        if (archive == null) {
            val result = executor.executeDetailedAsRoot(server, ThreeXUiRemoteScripts.cleanupNewInstall, 180)
            return PanelOperationResult(
                result.success,
                if (result.success) "The incomplete new 3x-ui installation was removed."
                else "3x-ui cleanup failed.",
                result.error ?: result.stderr
            )
        }
        if (!archive.matches(Regex("^/var/backups/moonvpn/3x-ui-[0-9]{8}T[0-9]{6}Z\\.tar\\.gz${'$'}"))) {
            return PanelOperationResult(false, "Backup path failed validation.")
        }
        val result = executor.executeDetailedAsRoot(server, ThreeXUiRemoteScripts.restore(archive), 300)
        return PanelOperationResult(
            result.success,
            if (result.success) "The previous 3x-ui installation was restored." else "3x-ui rollback failed.",
            result.error ?: result.stderr
        )
    }

    private fun encode(value: String): String = Base64.encodeToString(
        value.toByteArray(StandardCharsets.UTF_8),
        Base64.NO_WRAP
    )

    private fun marker(output: String, prefix: String): String? = output.lineSequence()
        .map(String::trim)
        .lastOrNull { it.startsWith(prefix) }
        ?.substringAfter('=')
        ?.takeIf(String::isNotBlank)
}
