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
    val error: String? = null,
    val detectedPanels: List<String> = emptyList(),
    val activeWebServices: List<String> = emptyList(),
    val memoryKb: Long = 0L,
    val swapKb: Long = 0L,
    val recommendedSwapGb: Int = 0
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
            printf 'memory_kb='; awk '/^MemTotal:/ {print $2}' /proc/meminfo
            printf 'swap_kb='; awk '/^SwapTotal:/ {print $2}' /proc/meminfo
            printf 'detected_panels='
            {
              if [ -d /opt/marzban ] || docker ps -a --format '{{.Names}}' 2>/dev/null | grep -qi '^marzban'; then echo MARZBAN; fi
              if [ -d /opt/pasarguard ] || docker ps -a --format '{{.Names}}' 2>/dev/null | grep -qi 'pasarguard'; then echo PASARGUARD; fi
              if [ -d /opt/marzneshin ] || command -v marzneshin >/dev/null 2>&1; then echo MARZNESHIN; fi
              if [ -d /opt/hiddify-manager ] || [ -d /opt/hiddify-config ]; then echo HIDDIFY; fi
              if command -v x-ui >/dev/null 2>&1 || [ -d /etc/x-ui ]; then echo THREE_X_UI; fi
              if [ -d /opt/remnawave ] || docker ps -a --format '{{.Names}}' 2>/dev/null | grep -qi 'remnawave'; then echo REMNAWAVE; fi
            } | sort -u | paste -sd, -
            printf '\nactive_web_services='
            {
              for service in nginx apache2 caddy haproxy; do
                systemctl is-active --quiet "${'$'}service" 2>/dev/null && echo "${'$'}service"
              done
              ss -lnt 2>/dev/null | awk '${'$'}4 ~ /:(80|443)$/ {print "port-" substr(${'$'}4, match(${'$'}4, /[0-9]+$/))}'
            } | sort -u | paste -sd, -
            printf '\n'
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

        val detectedPanels = values["detected_panels"].orEmpty()
            .split(',').map(String::trim).filter(String::isNotBlank).distinct()
        val activeWebServices = values["active_web_services"].orEmpty()
            .split(',').map(String::trim).filter(String::isNotBlank).distinct()
        val memoryKb = values["memory_kb"]?.toLongOrNull() ?: 0L
        val swapKb = values["swap_kb"]?.toLongOrNull() ?: 0L
        val selectedPanel = SetupFlowRepository.current().targetPanel
        val effectiveMemoryKb = memoryKb + swapKb
        val recommendedSwapGb = if (
            selectedPanel == PanelType.MARZBAN &&
            memoryKb in 1 until MIN_MARZBAN_RAM_KB &&
            effectiveMemoryKb < MIN_MARZBAN_EFFECTIVE_MEMORY_KB
        ) {
            2
        } else {
            0
        }
        val checks = listOf(
            "Operating system: ${values["os"] ?: "unknown"}",
            "Architecture: ${values["arch"] ?: "unknown"}",
            "Administrative access: ${if (values["root"] == "0") "available" else "required"}",
            "Docker: ${if (values["docker"] == "yes") "installed" else "will be installed"}",
            "Free disk: ${values["disk_kb"] ?: "unknown"} KB",
            "RAM: ${memoryKb.takeIf { it > 0 } ?: "unknown"} KB",
            "Swap: ${swapKb.takeIf { it > 0 } ?: 0} KB",
            if (detectedPanels.isEmpty()) "Existing panel: none detected"
            else "Existing panel(s): ${detectedPanels.joinToString()}",
            if (activeWebServices.isEmpty()) "Active web service: none detected"
            else "Active web service(s): ${activeWebServices.joinToString()}"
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
                },
            detectedPanels = detectedPanels,
            activeWebServices = activeWebServices,
            memoryKb = memoryKb,
            swapKb = swapKb,
            recommendedSwapGb = recommendedSwapGb
        )
    }

    private companion object {
        // Marzban database migrations and Xray may briefly exceed one GiB.
        // Require either adequate physical RAM or enough RAM+Swap headroom to
        // prevent the kernel from terminating the container with exit code 137.
        const val MIN_MARZBAN_RAM_KB = 1_800_000L
        const val MIN_MARZBAN_EFFECTIVE_MEMORY_KB = 2_500_000L
    }
}
