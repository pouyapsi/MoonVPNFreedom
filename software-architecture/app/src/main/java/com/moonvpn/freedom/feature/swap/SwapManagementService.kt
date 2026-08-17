package com.moonvpn.freedom.feature.swap

import com.moonvpn.freedom.data.model.ServerInfo
import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.server.ServerConnectionInfo

data class SwapStatus(
    val totalBytes: Long,
    val freeBytes: Long,
    val managedBytes: Long,
    val managedActive: Boolean
)

data class SwapOperationResult(
    val success: Boolean,
    val message: String,
    val status: SwapStatus? = null,
    val details: String = ""
)

object SwapSizeValidator {
    fun error(value: String): String? {
        val size = value.toIntOrNull()
        return if (size == null || size !in 1..16) {
            "Additional Swap size must be between 1 and 16 GB."
        } else null
    }
}

class SwapManagementService(
    private val executor: SshCommandExecutor = SshCommandExecutor()
) {
    suspend fun status(server: ServerInfo): SwapOperationResult {
        val result = executor.executeDetailedAsRoot(connection(server), statusCommand())
        val status = if (result.success) parseStatus(result.stdout) else null
        return SwapOperationResult(
            success = result.success && status != null,
            message = if (status != null) "Swap status loaded." else "Could not read Swap status.",
            status = status,
            details = if (result.success) "" else result.error ?: result.stderr
        )
    }

    suspend fun add(server: ServerInfo, additionalGigabytes: Int): SwapOperationResult {
        require(additionalGigabytes in 1..16) { "Additional Swap size must be between 1 and 16 GB." }
        val result = executor.executeDetailedAsRoot(
            server = connection(server),
            command = addCommand(additionalGigabytes),
            timeoutSeconds = 600
        )
        val status = if (result.success) parseStatus(result.stdout) else null
        return SwapOperationResult(
            success = result.success && status?.managedActive == true,
            message = if (result.success && status?.managedActive == true) {
                "MoonVPN Swap was created and verified."
            } else {
                "Swap creation failed; no unknown Swap file was changed."
            },
            status = status,
            details = if (result.success) "" else result.error ?: result.stderr.takeLast(4_000)
        )
    }

    suspend fun removeManaged(server: ServerInfo): SwapOperationResult {
        val result = executor.executeDetailedAsRoot(
            server = connection(server),
            command = removeCommand(),
            timeoutSeconds = 180
        )
        val status = if (result.success) parseStatus(result.stdout) else null
        return SwapOperationResult(
            success = result.success && status?.managedActive == false,
            message = if (result.success) {
                "Only the Swap file managed by MoonVPN was removed."
            } else {
                "Managed Swap removal failed."
            },
            status = status,
            details = if (result.success) "" else result.error ?: result.stderr.takeLast(4_000)
        )
    }

    private fun connection(server: ServerInfo) = ServerConnectionInfo(
        host = server.ip,
        port = server.sshPort,
        username = server.sshUsername,
        password = server.sshPassword
    )

    private fun statusCommand(): String = """
        set -euo pipefail
        total=${'$'}(awk '/SwapTotal:/ {printf "%.0f\n", ${'$'}2 * 1024}' /proc/meminfo)
        free=${'$'}(awk '/SwapFree:/ {printf "%.0f\n", ${'$'}2 * 1024}' /proc/meminfo)
        managed=0
        active=0
        if [ -e /swapfile.moonvpn ]; then
          managed=${'$'}(stat -c '%s' /swapfile.moonvpn 2>/dev/null || echo 0)
        fi
        if swapon --show=NAME --noheadings 2>/dev/null | awk '{print ${'$'}1}' | grep -Fxq /swapfile.moonvpn; then
          active=1
        fi
        printf 'MOON_SWAP_TOTAL=%s\n' "${'$'}total"
        printf 'MOON_SWAP_FREE=%s\n' "${'$'}free"
        printf 'MOON_SWAP_MANAGED=%s\n' "${'$'}managed"
        printf 'MOON_SWAP_ACTIVE=%s\n' "${'$'}active"
    """.trimIndent()

    private fun addCommand(gigabytes: Int): String = """
        set -euo pipefail
        size_gb='$gigabytes'
        bytes=${'$'}((size_gb * 1024 * 1024 * 1024))
        reserve=${'$'}((512 * 1024 * 1024))
        available=${'$'}(df -PB1 / | awk 'NR==2 {print ${'$'}4}')
        if swapon --show=NAME --noheadings 2>/dev/null | awk '{print ${'$'}1}' | grep -Fxq /swapfile.moonvpn; then
          current=${'$'}(stat -c '%s' /swapfile.moonvpn)
          if [ "${'$'}current" -eq "${'$'}bytes" ]; then
            ${statusCommand()}
            exit 0
          fi
          echo 'MoonVPN Swap already exists with a different size. Remove it before resizing.' >&2
          exit 42
        fi
        if [ -e /swapfile.moonvpn ]; then
          echo 'An inactive /swapfile.moonvpn already exists; refusing to overwrite it.' >&2
          exit 43
        fi
        if [ "${'$'}available" -lt "${'$'}((bytes + reserve))" ]; then
          echo 'Not enough free disk space while preserving a 512 MB reserve.' >&2
          exit 44
        fi
        cleanup_failed_swap() { swapoff /swapfile.moonvpn 2>/dev/null || true; rm -f /swapfile.moonvpn; }
        trap cleanup_failed_swap ERR
        if command -v fallocate >/dev/null 2>&1; then
          fallocate -l "${'$'}bytes" /swapfile.moonvpn
        else
          dd if=/dev/zero of=/swapfile.moonvpn bs=1M count="${'$'}((size_gb * 1024))" status=none
        fi
        chmod 600 /swapfile.moonvpn
        mkswap /swapfile.moonvpn >/dev/null
        if ! swapon /swapfile.moonvpn 2>/tmp/moonvpn-swap-error; then
          rm -f /swapfile.moonvpn
          dd if=/dev/zero of=/swapfile.moonvpn bs=1M count="${'$'}((size_gb * 1024))" status=none
          chmod 600 /swapfile.moonvpn
          mkswap /swapfile.moonvpn >/dev/null
          swapon /swapfile.moonvpn
        fi
        mkdir -p /var/backups/moonvpn/swap
        chmod 700 /var/backups/moonvpn/swap
        cp -a /etc/fstab /var/backups/moonvpn/swap/fstab-before 2>/dev/null || true
        awk '${'$'}1 != "/swapfile.moonvpn" {print}' /etc/fstab > /etc/fstab.moonvpn
        printf '/swapfile.moonvpn none swap sw 0 0\n' >> /etc/fstab.moonvpn
        install -m 644 /etc/fstab.moonvpn /etc/fstab
        rm -f /etc/fstab.moonvpn /tmp/moonvpn-swap-error
        trap - ERR
        ${statusCommand()}
    """.trimIndent()

    private fun removeCommand(): String = """
        set -euo pipefail
        if swapon --show=NAME --noheadings 2>/dev/null | awk '{print ${'$'}1}' | grep -Fxq /swapfile.moonvpn; then
          swapoff /swapfile.moonvpn
        fi
        if [ -e /swapfile.moonvpn ]; then
          test "${'$'}(stat -c '%U:%G:%a' /swapfile.moonvpn)" = 'root:root:600'
          rm -f /swapfile.moonvpn
        fi
        awk '${'$'}1 != "/swapfile.moonvpn" {print}' /etc/fstab > /etc/fstab.moonvpn
        install -m 644 /etc/fstab.moonvpn /etc/fstab
        rm -f /etc/fstab.moonvpn
        ${statusCommand()}
    """.trimIndent()

    private fun parseStatus(output: String): SwapStatus? {
        fun value(prefix: String) = output.lineSequence()
            .lastOrNull { it.startsWith(prefix) }
            ?.substringAfter(prefix)?.trim()?.toLongOrNull()
        return SwapStatus(
            totalBytes = value("MOON_SWAP_TOTAL=") ?: return null,
            freeBytes = value("MOON_SWAP_FREE=") ?: return null,
            managedBytes = value("MOON_SWAP_MANAGED=") ?: return null,
            managedActive = value("MOON_SWAP_ACTIVE=") == 1L
        )
    }
}
