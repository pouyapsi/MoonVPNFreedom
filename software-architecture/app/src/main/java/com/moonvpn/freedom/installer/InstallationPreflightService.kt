package com.moonvpn.freedom.installer

import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.repository.ServerRepository
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.feature.setup.SetupFlowRepository
import com.moonvpn.freedom.feature.setup.SetupMode

data class InstallationPreflightResult(
    val ready: Boolean,
    val checks: List<String>,
    val requiresBackupUpload: Boolean,
    val error: String? = null
)

class InstallationPreflightService(
    private val executor: SshCommandExecutor = SshCommandExecutor()
) {
    suspend fun inspect(): InstallationPreflightResult {
        val saved = ServerRepository.getServer()
            ?: return InstallationPreflightResult(
                ready = false,
                checks = emptyList(),
                requiresBackupUpload = false,
                error = "Server information is missing."
            )

        val server = ServerConnectionInfo(
            host = saved.ip,
            port = saved.sshPort,
            username = saved.sshUsername,
            password = saved.sshPassword,
            domain = saved.domain
        )

        val command = """
            set -eu
            printf 'os='; uname -s
            printf 'arch='; uname -m
            printf 'root='; id -u
            printf 'docker='; command -v docker >/dev/null 2>&1 && echo yes || echo no
            printf 'disk_kb='; df -Pk / | awk 'NR==2 {print $4}'
        """.trimIndent()

        val result = executor.executeDetailedAsRoot(server, command)
        if (!result.success) {
            return InstallationPreflightResult(
                ready = false,
                checks = emptyList(),
                requiresBackupUpload = false,
                error = result.error ?: result.stderr.ifBlank {
                    "Server preflight failed."
                }
            )
        }

        val values = result.stdout.lineSequence()
            .mapNotNull { line ->
                val separator = line.indexOf('=')
                if (separator <= 0) null
                else line.take(separator) to line.drop(separator + 1).trim()
            }
            .toMap()

        val checks = listOf(
            "Operating system: ${values["os"] ?: "unknown"}",
            "Architecture: ${values["arch"] ?: "unknown"}",
            "Administrative access: ${if (values["root"] == "0") "available" else "required"}",
            "Docker: ${if (values["docker"] == "yes") "installed" else "will be installed"}",
            "Free disk: ${values["disk_kb"] ?: "unknown"} KB"
        )
        val rootAvailable = values["root"] == "0"
        val diskAvailable = (values["disk_kb"]?.toLongOrNull() ?: 0L) >= 2_000_000L

        return InstallationPreflightResult(
            ready = rootAvailable && diskAvailable,
            checks = checks,
            requiresBackupUpload =
                SetupFlowRepository.current().mode == SetupMode.MIGRATION,
            error =
                when {
                    !rootAvailable -> "Root or password-based sudo access is required."
                    !diskAvailable -> "At least 2 GB of free disk space is required."
                    else -> null
                }
        )
    }
}
