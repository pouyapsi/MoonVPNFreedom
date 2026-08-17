package com.moonvpn.freedom.automation.panelv2

import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.installer.PanelType

class PanelAutomationCoordinator(
    private val executor: SshCommandExecutor = SshCommandExecutor()
) {
    suspend fun preflight(
        server: ServerConnectionInfo,
        panel: PanelType
    ): PanelPreflightResult {
        val profile = requireNotNull(OfficialPanelCommandCatalog.profileFor(panel)) {
            "No Panel Automation V2 profile exists for $panel."
        }
        val result = executor.executeDetailedAsRoot(
            server = server,
            command = """
                set -euo pipefail
                . /etc/os-release
                os=${'$'}{ID:-unknown}
                arch=${'$'}(uname -m)
                disk=${'$'}(df -Pk / | awk 'NR==2{print ${'$'}4}')
                memory=${'$'}(awk '/MemTotal/{print ${'$'}2}' /proc/meminfo)
                printf 'MOON_PREFLIGHT=%s|%s|%s|%s\n' \
                  "${'$'}os" "${'$'}arch" "${'$'}disk" "${'$'}memory"
            """.trimIndent()
        )
        if (!result.success) {
            return PanelPreflightResult(
                success = false,
                operatingSystem = "",
                architecture = "",
                freeDiskKiB = 0,
                memoryKiB = 0,
                message = result.error ?: result.stderr
            )
        }
        val values = result.stdout.lineSequence()
            .lastOrNull { it.startsWith("MOON_PREFLIGHT=") }
            ?.substringAfter('=')
            ?.split('|')
            .orEmpty()
        if (values.size != 4) {
            return PanelPreflightResult(
                false, "", "", 0, 0, "Server preflight returned an invalid response."
            )
        }
        val os = values[0].lowercase()
        val disk = values[2].toLongOrNull() ?: 0
        val memory = values[3].toLongOrNull() ?: 0
        val supported = os in profile.supportedOperatingSystems
        val resourceOk = disk >= MIN_DISK_KIB && memory >= MIN_MEMORY_KIB
        return PanelPreflightResult(
            success = supported && resourceOk,
            operatingSystem = os,
            architecture = values[1],
            freeDiskKiB = disk,
            memoryKiB = memory,
            message = when {
                !supported -> "${profile.displayName} is not approved for $os by this profile."
                disk < MIN_DISK_KIB -> "At least 2 GB free disk is required."
                memory < MIN_MEMORY_KIB -> "At least 512 MB RAM is required."
                else -> "Preflight passed."
            }
        )
    }

    suspend fun createBackup(
        server: ServerConnectionInfo,
        panel: PanelType
    ): PanelAutomationResult {
        val profile = requireNotNull(OfficialPanelCommandCatalog.profileFor(panel))
        val slug = panel.name.lowercase().replace('_', '-')
        val pathLines = profile.backupPaths.joinToString("\n") { path ->
            val clean = path.removePrefix("/")
            """[ -e "/$clean" ] && paths="${'$'}paths $clean" || true"""
        }
        val result = executor.executeDetailedAsRoot(
            server = server,
            command = """
                set -euo pipefail
                dir=/var/backups/moonvpn
                mkdir -p "${'$'}dir"
                stamp=${'$'}(date -u +%Y%m%dT%H%M%SZ)
                archive="${'$'}dir/$slug-${'$'}stamp.tar.gz"
                paths=""
                $pathLines
                if [ -z "${'$'}paths" ]; then
                  echo MOON_BACKUP=NONE
                  exit 0
                fi
                tar -C / -czf "${'$'}archive" ${'$'}paths
                chmod 600 "${'$'}archive"
                sha256sum "${'$'}archive" > "${'$'}archive.sha256"
                chmod 600 "${'$'}archive.sha256"
                echo "MOON_BACKUP=${'$'}archive"
            """.trimIndent(),
            timeoutSeconds = 300
        )
        val archive = result.stdout.lineSequence()
            .lastOrNull { it.startsWith("MOON_BACKUP=") }
            ?.substringAfter('=')
            ?.takeUnless { it == "NONE" }
        return PanelAutomationResult(
            success = result.success,
            message = if (archive == null) {
                "No previous ${profile.displayName} installation was found."
            } else {
                "${profile.displayName} backup created."
            },
            details = result.error ?: result.stderr,
            backupArchive = archive
        )
    }

    suspend fun discoverApi(
        server: ServerConnectionInfo,
        panel: PanelType
    ): PanelAutomationResult {
        val profile = requireNotNull(OfficialPanelCommandCatalog.profileFor(panel))
        val result = executor.executeDetailedAsRoot(
            server = server,
            command = profile.apiDiscoveryCommand,
            timeoutSeconds = 60
        )
        return PanelAutomationResult(
            success = result.success,
            message = if (result.success) {
                "${profile.displayName} API discovery returned evidence."
            } else {
                "${profile.displayName} API schema was not discovered."
            },
            details = (result.stdout + "\n" + (result.error ?: result.stderr)).trim()
        )
    }

    suspend fun install(
        server: ServerConnectionInfo,
        panel: PanelType,
        suppliedInputs: Set<String>
    ): PanelAutomationResult {
        val profile = requireNotNull(OfficialPanelCommandCatalog.profileFor(panel))
        val missing = profile.requiredInputs - suppliedInputs
        if (missing.isNotEmpty()) {
            return PanelAutomationResult(
                success = false,
                message = "Required inputs are missing: ${missing.sorted().joinToString()}."
            )
        }
        if (profile.automationLevel != AutomationLevel.AUTOMATIC) {
            return PanelAutomationResult(
                success = false,
                message = "${profile.displayName} is gated for guided/version-tested installation.",
                details = profile.installCommand.orEmpty()
            )
        }
        val command = profile.installCommand
            ?: return PanelAutomationResult(false, "No automatic installer is defined.")
        val result = executor.executeDetailedAsRoot(
            server = server,
            command = command,
            timeoutSeconds = 1_500
        )
        return PanelAutomationResult(
            success = result.success,
            message = if (result.success) {
                "${profile.displayName} installer completed; verification is still required."
            } else {
                "${profile.displayName} installation failed."
            },
            details = result.error ?: result.stderr
        )
    }

    suspend fun verify(
        server: ServerConnectionInfo,
        panel: PanelType
    ): PanelAutomationResult {
        val profile = requireNotNull(OfficialPanelCommandCatalog.profileFor(panel))
        val result = executor.executeDetailedAsRoot(
            server = server,
            command = profile.verifyCommand,
            timeoutSeconds = 120
        )
        return PanelAutomationResult(
            success = result.success,
            message = if (result.success) {
                "${profile.displayName} service verification passed."
            } else {
                "${profile.displayName} service verification failed."
            },
            details = result.error ?: result.stderr
        )
    }

    private companion object {
        const val MIN_DISK_KIB = 2_000_000L
        const val MIN_MEMORY_KIB = 450_000L
    }
}
