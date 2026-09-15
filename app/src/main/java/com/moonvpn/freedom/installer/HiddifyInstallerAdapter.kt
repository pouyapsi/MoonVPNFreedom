package com.moonvpn.freedom.installer

import android.util.Base64
import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.installer.panels.hiddify.HiddifyInspection
import com.moonvpn.freedom.installer.panels.hiddify.HiddifyPreflightPolicy
import com.moonvpn.freedom.installer.panels.hiddify.HiddifyProvisioningProfile
import com.moonvpn.freedom.installer.panels.hiddify.HiddifyRemoteScripts
import com.moonvpn.freedom.provisioning.InboundChoice
import java.nio.charset.StandardCharsets

class HiddifyInstallerAdapter(
    private val executor: SshCommandExecutor = SshCommandExecutor()
) : PanelInstallerAdapter {
    override val panel = PanelType.HIDDIFY

    override suspend fun createBackup(server: ServerConnectionInfo): PanelBackup {
        val result = executor.executeDetailedAsRoot(server, HiddifyRemoteScripts.createBackup, 300)
        check(result.success) {
            listOfNotNull(result.error, result.stderr.ifBlank { null }, result.stdout.ifBlank { null })
                .joinToString("\n")
                .ifBlank { "Could not create the Hiddify backup." }
        }
        val path = result.stdout.lineSequence().map(String::trim)
            .lastOrNull { it == "NONE" || it.startsWith("/var/backups/moonvpn/hiddify-") }
        return PanelBackup(path?.takeUnless { it == "NONE" })
    }

    override suspend fun install(server: ServerConnectionInfo): PanelOperationResult =
        install(server, emptyList())

    override suspend fun install(
        server: ServerConnectionInfo,
        requestedInbounds: List<InboundChoice>
    ): PanelOperationResult {
        val adminPassword = validatedAdminPassword(server)
            ?: return PanelOperationResult(
                false,
                "Hiddify requires an administrator password of at least 12 characters."
            )
        val publicHost = normalizedPublicHost(server)
            ?: return PanelOperationResult(
                false,
                "Hiddify requires a valid public domain before installation."
            )
        val profile = HiddifyProvisioningProfile.serialize(requestedInbounds).getOrElse { error ->
            return PanelOperationResult(false, error.message ?: "The Hiddify protocol profile is invalid.")
        }
        val inspectionResult = executor.executeDetailedAsRoot(server, HiddifyRemoteScripts.inspect)
        if (!inspectionResult.success) {
            return PanelOperationResult(
                false,
                "Hiddify preflight failed.",
                inspectionResult.error ?: inspectionResult.stderr
            )
        }
        val inspection = HiddifyInspection.parse(inspectionResult.stdout)
            ?: return PanelOperationResult(false, "Hiddify preflight returned no valid result.")
        val reason = HiddifyPreflightPolicy.validate(
            os = inspection.os,
            version = inspection.version,
            memoryKiB = inspection.memoryKiB,
            diskKiB = inspection.diskKiB,
            conflictingServices = inspection.conflictingServices,
            existingHiddify = inspection.existingHiddify,
            ownedByMoonVpn = inspection.ownedByMoonVpn
        )
        if (reason != null) return PanelOperationResult(false, reason)

        val result = executor.executeDetailedAsRoot(
            server,
            HiddifyRemoteScripts.install(encode(publicHost), encode(profile), encode(adminPassword)),
            3_060
        )
        val url = marker(result.stdout, "MOON_PANEL_URL=")
        val secret = marker(result.stdout, "MOON_PANEL_SECRET=")
        return PanelOperationResult(
            success = result.success,
            message = if (result.success) {
                "Hiddify was installed or safely resumed and its password-protected administrator login was verified."
            } else {
                "Hiddify installation failed. The MoonGate-owned partial installation was kept for Resume."
            },
            details = result.error ?: result.stderr,
            panelUrl = url,
            panelUsername = secret,
            panelPassword = adminPassword.takeIf { result.success },
            deliveryEvidence = hiddifyDeliveryEvidence(
                result.success,
                url,
                secret,
                adminPassword,
                requestedInbounds
            )
        )
    }

    override suspend fun verify(server: ServerConnectionInfo): PanelOperationResult =
        verify(server, emptyList())

    override suspend fun verify(
        server: ServerConnectionInfo,
        requestedInbounds: List<InboundChoice>
    ): PanelOperationResult {
        val adminPassword = validatedAdminPassword(server)
            ?: return PanelOperationResult(
                false,
                "Hiddify verification requires an administrator password of at least 12 characters."
            )
        val publicHost = normalizedPublicHost(server)
            ?: return PanelOperationResult(
                false,
                "Hiddify verification requires the configured public domain."
            )
        val profile = HiddifyProvisioningProfile.serialize(requestedInbounds).getOrElse { error ->
            return PanelOperationResult(false, error.message ?: "The Hiddify protocol profile is invalid.")
        }
        val result = executor.executeDetailedAsRoot(
            server,
            HiddifyRemoteScripts.verify(encode(publicHost), encode(profile), encode(adminPassword)),
            900
        )
        val url = marker(result.stdout, "MOON_PANEL_URL=")
        val secret = marker(result.stdout, "MOON_PANEL_SECRET=")
        return PanelOperationResult(
            success = result.success,
            message = if (result.success) {
                "Hiddify service, public web ports and password-protected administrator login were verified."
            } else {
                "Hiddify verification failed. Resume can safely retry the saved verification step."
            },
            details = result.error ?: result.stderr,
            panelUrl = url,
            panelUsername = secret,
            panelPassword = adminPassword.takeIf { result.success },
            deliveryEvidence = hiddifyDeliveryEvidence(
                result.success,
                url,
                secret,
                adminPassword,
                requestedInbounds
            )
        )
    }

    override suspend fun rollback(server: ServerConnectionInfo, backup: PanelBackup): PanelOperationResult {
        val archive = backup.remoteArchive ?: return PanelOperationResult(
            false,
            "No previous Hiddify installation existed; automatic destructive uninstall was skipped."
        )
        if (!archive.matches(Regex("^/var/backups/moonvpn/hiddify-[0-9]{8}T[0-9]{6}Z\\.tar\\.gz${'$'}"))) {
            return PanelOperationResult(false, "Backup path failed validation.")
        }
        val result = executor.executeDetailedAsRoot(server, HiddifyRemoteScripts.restore(archive), 600)
        return PanelOperationResult(
            result.success,
            if (result.success) "Previous Hiddify files were restored." else "Hiddify rollback failed.",
            result.error ?: result.stderr
        )
    }

    private fun marker(output: String, prefix: String): String? = output.lineSequence()
        .map(String::trim)
        .lastOrNull { it.startsWith(prefix) }
        ?.substringAfter('=')
        ?.takeIf(String::isNotBlank)

    private fun hiddifyDeliveryEvidence(
        success: Boolean,
        panelUrl: String?,
        secret: String?,
        adminPassword: String,
        requestedInbounds: List<InboundChoice>
    ): PanelDeliveryEvidence? =
        if (success &&
            panelUrl?.startsWith("https://") == true &&
            secret?.matches(UUID_PATTERN) == true &&
            adminPassword.length >= MIN_ADMIN_PASSWORD_LENGTH
        ) {
            PanelDeliveryEvidence(
                inbounds = requestedInbounds,
                hostConfigured = true,
                subscriptionFetched = true,
                endpointReachable = true,
                testUserDeleted = true
            )
        } else {
            null
        }

    private companion object {
        const val MIN_ADMIN_PASSWORD_LENGTH = 12
        val UUID_PATTERN = Regex(
            "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}${'$'}"
        )
        val DOMAIN_PATTERN = Regex(
            "^(?=.{1,253}${'$'})(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,63}${'$'}"
        )
    }

    private fun normalizedPublicHost(server: ServerConnectionInfo): String? = server.domain
        ?.trim()
        ?.lowercase()
        ?.trimEnd('.')
        ?.takeIf(DOMAIN_PATTERN::matches)

    private fun validatedAdminPassword(server: ServerConnectionInfo): String? = server.panelPassword
        ?.takeIf { password ->
            password.length >= MIN_ADMIN_PASSWORD_LENGTH && password.none { it.isISOControl() }
        }

    private fun encode(value: String): String = Base64.encodeToString(
        value.toByteArray(StandardCharsets.UTF_8),
        Base64.NO_WRAP
    )
}
