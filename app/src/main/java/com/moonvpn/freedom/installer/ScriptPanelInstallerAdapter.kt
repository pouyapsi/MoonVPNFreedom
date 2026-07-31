package com.moonvpn.freedom.installer

import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.server.ServerConnectionInfo

data class ScriptPanelSpec(
    val panel: PanelType,
    val slug: String,
    val backupPaths: List<String>,
    val installCommand: String,
    val verifyCommand: String,
    val restartCommand: String,
    val installTimeoutSeconds: Long = 1_200
)

/**
 * Transactional adapter for panels that publish an official shell installer.
 * Paths and commands are static application-owned values, never user input.
 */
class ScriptPanelInstallerAdapter(
    private val spec: ScriptPanelSpec,
    private val executor: SshCommandExecutor = SshCommandExecutor()
) : PanelInstallerAdapter {
    override val panel: PanelType = spec.panel

    override suspend fun createBackup(server: ServerConnectionInfo): PanelBackup {
        val pathChecks = spec.backupPaths.joinToString("\n") { path ->
            """[ -e "$path" ] && paths="${'$'}paths ${path.removePrefix("/")}" """
        }
        val result = executor.executeDetailedAsRoot(
            server = server,
            timeoutSeconds = 300,
            command = """
                set -eu
                backup_dir=/var/backups/moonvpn
                install -d -m 700 "${'$'}backup_dir"
                stamp=${'$'}(date -u +%Y%m%dT%H%M%SZ)
                archive="${'$'}backup_dir/${spec.slug}-${'$'}stamp.tar.gz"
                paths=""
                $pathChecks
                if [ -z "${'$'}paths" ]; then
                  echo NONE
                else
                  tar -C / -czf "${'$'}archive" ${'$'}paths
                  chmod 600 "${'$'}archive"
                  echo "${'$'}archive"
                fi
            """.trimIndent()
        )
        check(result.success) {
            result.error ?: result.stderr.ifBlank { "Panel backup failed." }
        }
        val prefix = "/var/backups/moonvpn/${spec.slug}-"
        val archive = result.stdout.lineSequence()
            .map(String::trim)
            .lastOrNull { it == "NONE" || it.startsWith(prefix) }
        return PanelBackup(archive?.takeUnless { it == "NONE" })
    }

    override suspend fun install(server: ServerConnectionInfo): PanelOperationResult {
        val command = renderInstallCommand(server)
        val result = executor.executeDetailedAsRoot(
            server = server,
            command = "set -eu\n$command",
            timeoutSeconds = spec.installTimeoutSeconds
        )
        return result.toOperation(
            successMessage = "${spec.panel} installation completed.",
            failureMessage = "${spec.panel} installation failed."
        )
    }

    private fun renderInstallCommand(server: ServerConnectionInfo): String {
        if (!spec.installCommand.contains("{{DOMAIN}}")) return spec.installCommand
        val domain = server.domain?.trim()?.lowercase().orEmpty()
        require(
            Regex("^(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,63}$")
                .matches(domain)
        ) { "${spec.panel} requires a valid domain before installation." }
        return spec.installCommand.replace("{{DOMAIN}}", domain)
    }

    override suspend fun verify(server: ServerConnectionInfo): PanelOperationResult {
        val result = executor.executeDetailedAsRoot(
            server = server,
            command = "set -eu\n${spec.verifyCommand}",
            timeoutSeconds = 120
        )
        return result.toOperation(
            successMessage = "${spec.panel} service was verified.",
            failureMessage = "${spec.panel} verification failed."
        )
    }

    override suspend fun rollback(
        server: ServerConnectionInfo,
        backup: PanelBackup
    ): PanelOperationResult {
        val archive = backup.remoteArchive ?: return PanelOperationResult(
            success = false,
            message = "No previous installation existed; automatic restore was skipped."
        )
        val pattern = Regex(
            "^/var/backups/moonvpn/${Regex.escape(spec.slug)}-[0-9]{8}T[0-9]{6}Z\\.tar\\.gz$"
        )
        if (!pattern.matches(archive)) {
            return PanelOperationResult(false, "Backup archive path failed validation.")
        }
        val result = executor.executeDetailedAsRoot(
            server = server,
            timeoutSeconds = 300,
            command = """
                set -eu
                test -f "$archive"
                tar -C / -xzf "$archive"
                ${spec.restartCommand}
            """.trimIndent()
        )
        return result.toOperation(
            successMessage = "Previous ${spec.panel} files were restored.",
            failureMessage = "Rollback failed; backup remains at $archive."
        )
    }
}

private fun com.moonvpn.freedom.data.network.SshCommandResult.toOperation(
    successMessage: String,
    failureMessage: String
) = PanelOperationResult(
    success = success,
    message = if (success) successMessage else failureMessage,
    details = error ?: stderr
)
