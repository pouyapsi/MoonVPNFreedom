package com.moonvpn.freedom.feature.swap

import com.moonvpn.freedom.data.model.ServerInfo
import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.server.ServerConnectionInfo

data class SwapStatus(
    val totalBytes: Long,
    val freeBytes: Long,
    val managedBytes: Long,
    val managedActive: Boolean,
    val swappiness: Int
)
data class SwapOperationResult(
    val success: Boolean, val message: String, val status: SwapStatus? = null, val details: String = ""
)

object SwapSizeValidator {
    fun error(value: String): String? {
        val gigabytes = value.toIntOrNull()
        return if (gigabytes == null || gigabytes !in 1..16) {
            "Additional Swap size must be between 1 and 16 GB."
        } else null
    }
}

class SwapManagementService(private val executor: SshCommandExecutor = SshCommandExecutor()) {
    suspend fun status(server: ServerInfo): SwapOperationResult {
        val result = executor.executeDetailedAsRoot(connection(server), statusCommand())
        val parsed = if (result.success) parseStatus(result.stdout) else null
        return SwapOperationResult(parsed != null,
            if (parsed != null) "Swap status loaded." else "Could not read Swap status.", parsed,
            if (result.success) "" else result.error ?: result.stderr)
    }

    suspend fun add(server: ServerInfo, gigabytes: Int): SwapOperationResult {
        require(gigabytes in 1..16)
        val result = executor.executeDetailedAsRoot(connection(server), addCommand(gigabytes), timeoutSeconds = 600)
        val parsed = if (result.success) parseStatus(result.stdout) else null
        return SwapOperationResult(
            result.success && parsed?.managedActive == true,
            if (result.success && parsed?.managedActive == true) "MoonGate Swap was created and verified."
            else "Swap creation failed; other Swap devices were not changed.", parsed,
            if (result.success) "" else result.error ?: result.stderr.takeLast(4_000))
    }

    suspend fun optimizeSwappiness(server: ServerInfo): SwapOperationResult {
        val result = executor.executeDetailedAsRoot(
            connection(server),
            optimizeSwappinessCommand(),
            timeoutSeconds = 120
        )
        val parsed = if (result.success) parseStatus(result.stdout) else null
        val verified = result.success && parsed?.swappiness == OPTIMIZED_SWAPPINESS
        return SwapOperationResult(
            verified,
            if (verified) "Swappiness was optimized and verified at $OPTIMIZED_SWAPPINESS."
            else "Swappiness optimization could not be verified.",
            parsed,
            if (result.success) "" else result.error ?: result.stderr.takeLast(4_000)
        )
    }

    suspend fun removeManaged(server: ServerInfo): SwapOperationResult {
        val result = executor.executeDetailedAsRoot(connection(server), removeCommand(), timeoutSeconds = 180)
        val parsed = if (result.success) parseStatus(result.stdout) else null
        return SwapOperationResult(
            result.success && parsed?.managedActive == false,
            if (result.success) "Only the Swap file managed by MoonGate was removed." else "Managed Swap removal failed.",
            parsed, if (result.success) "" else result.error ?: result.stderr.takeLast(4_000))
    }

    private fun connection(server: ServerInfo) = ServerConnectionInfo(
        host = server.ip, port = server.sshPort, username = server.sshUsername, password = server.sshPassword)

    private fun statusCommand() = """
        set -euo pipefail
        total=${'$'}(awk '/SwapTotal:/ {printf "%.0f\n", ${'$'}2 * 1024}' /proc/meminfo)
        free=${'$'}(awk '/SwapFree:/ {printf "%.0f\n", ${'$'}2 * 1024}' /proc/meminfo)
        managed=0; active=0
        [ ! -e /swapfile.moonvpn ] || managed=${'$'}(stat -c '%s' /swapfile.moonvpn)
        if swapon --show=NAME --noheadings 2>/dev/null | awk '{print ${'$'}1}' | grep -Fxq /swapfile.moonvpn; then active=1; fi
        printf 'MOON_SWAP_TOTAL=%s\n' "${'$'}total"
        printf 'MOON_SWAP_FREE=%s\n' "${'$'}free"
        printf 'MOON_SWAP_MANAGED=%s\n' "${'$'}managed"
        printf 'MOON_SWAP_ACTIVE=%s\n' "${'$'}active"
        printf 'MOON_SWAP_SWAPPINESS=%s\n' "${'$'}(sysctl -n vm.swappiness 2>/dev/null || echo 60)"
    """.trimIndent()

    private fun addCommand(gigabytes: Int) = """
        set -euo pipefail
        size_gb='$gigabytes'; bytes=${'$'}((size_gb * 1024 * 1024 * 1024)); reserve=${'$'}((512 * 1024 * 1024))
        available=${'$'}(df -PB1 / | awk 'NR==2 {print ${'$'}4}')
        optimize_swappiness() {
          mkdir -p /var/backups/moonvpn/swap; chmod 700 /var/backups/moonvpn/swap
          if [ ! -f /var/backups/moonvpn/swap/swappiness-before ]; then
            sysctl -n vm.swappiness > /var/backups/moonvpn/swap/swappiness-before
            chmod 600 /var/backups/moonvpn/swap/swappiness-before
          fi
          printf 'vm.swappiness=$OPTIMIZED_SWAPPINESS\n' > /etc/sysctl.d/99-moonvpn-swap.conf
          chmod 644 /etc/sysctl.d/99-moonvpn-swap.conf
          sysctl -w vm.swappiness=$OPTIMIZED_SWAPPINESS >/dev/null
          [ "${'$'}(sysctl -n vm.swappiness)" = '$OPTIMIZED_SWAPPINESS' ]
        }
        if swapon --show=NAME --noheadings 2>/dev/null | awk '{print ${'$'}1}' | grep -Fxq /swapfile.moonvpn; then
          current=${'$'}(stat -c '%s' /swapfile.moonvpn)
          if [ "${'$'}current" -eq "${'$'}bytes" ]; then optimize_swappiness; ${statusCommand()}; exit 0; fi
          echo 'MoonGate Swap already exists with a different size. Remove it before resizing.' >&2; exit 42
        fi
        [ ! -e /swapfile.moonvpn ] || { echo 'An inactive /swapfile.moonvpn already exists; refusing to overwrite it.' >&2; exit 43; }
        [ "${'$'}available" -ge "${'$'}((bytes + reserve))" ] || { echo 'Not enough disk space while preserving a 512 MB reserve.' >&2; exit 44; }
        cleanup_failed_swap() { swapoff /swapfile.moonvpn 2>/dev/null || true; rm -f /swapfile.moonvpn; }
        trap cleanup_failed_swap ERR
        if command -v fallocate >/dev/null 2>&1; then fallocate -l "${'$'}bytes" /swapfile.moonvpn; else
          dd if=/dev/zero of=/swapfile.moonvpn bs=1M count="${'$'}((size_gb * 1024))" status=none
        fi
        chmod 600 /swapfile.moonvpn; mkswap /swapfile.moonvpn >/dev/null
        if ! swapon /swapfile.moonvpn 2>/dev/null; then
          rm -f /swapfile.moonvpn
          dd if=/dev/zero of=/swapfile.moonvpn bs=1M count="${'$'}((size_gb * 1024))" status=none
          chmod 600 /swapfile.moonvpn; mkswap /swapfile.moonvpn >/dev/null; swapon /swapfile.moonvpn
        fi
        mkdir -p /var/backups/moonvpn/swap; chmod 700 /var/backups/moonvpn/swap
        cp -a /etc/fstab /var/backups/moonvpn/swap/fstab-before 2>/dev/null || true
        awk '${'$'}1 != "/swapfile.moonvpn" {print}' /etc/fstab > /etc/fstab.moonvpn
        printf '/swapfile.moonvpn none swap sw 0 0\n' >> /etc/fstab.moonvpn
        install -m 644 /etc/fstab.moonvpn /etc/fstab; rm -f /etc/fstab.moonvpn
        # A VPN panel should prefer RAM and use Swap only under real pressure.
        # Keep this in a dedicated file so MoonGate never rewrites unrelated
        # sysctl settings owned by the user or the distribution.
        optimize_swappiness || {
          echo 'Swap was enabled, but vm.swappiness could not be verified.' >&2
          exit 45
        }
        trap - ERR
        ${statusCommand()}
    """.trimIndent()

    private fun optimizeSwappinessCommand() = """
        set -euo pipefail
        total_kib=${'$'}(awk '/SwapTotal:/ {print ${'$'}2}' /proc/meminfo)
        [ "${'$'}{total_kib:-0}" -gt 0 ] || {
          echo 'No active Swap is available for swappiness optimization.' >&2
          exit 46
        }
        mkdir -p /var/backups/moonvpn/swap; chmod 700 /var/backups/moonvpn/swap
        if [ ! -f /var/backups/moonvpn/swap/swappiness-before ]; then
          sysctl -n vm.swappiness > /var/backups/moonvpn/swap/swappiness-before
          chmod 600 /var/backups/moonvpn/swap/swappiness-before
        fi
        printf 'vm.swappiness=$OPTIMIZED_SWAPPINESS\n' > /etc/sysctl.d/99-moonvpn-swap.conf
        chmod 644 /etc/sysctl.d/99-moonvpn-swap.conf
        sysctl -w vm.swappiness=$OPTIMIZED_SWAPPINESS >/dev/null
        [ "${'$'}(sysctl -n vm.swappiness)" = '$OPTIMIZED_SWAPPINESS' ]
        ${statusCommand()}
    """.trimIndent()

    private fun removeCommand() = """
        set -euo pipefail
        if swapon --show=NAME --noheadings 2>/dev/null | awk '{print ${'$'}1}' | grep -Fxq /swapfile.moonvpn; then swapoff /swapfile.moonvpn; fi
        if [ -e /swapfile.moonvpn ]; then
          test "${'$'}(stat -c '%U:%G:%a' /swapfile.moonvpn)" = 'root:root:600'; rm -f /swapfile.moonvpn
        fi
        rm -f /etc/sysctl.d/99-moonvpn-swap.conf
        if [ -f /var/backups/moonvpn/swap/swappiness-before ]; then
          previous=${'$'}(cat /var/backups/moonvpn/swap/swappiness-before)
          case "${'$'}previous" in (*[!0-9]*|'') previous=60;; esac
          sysctl -w "vm.swappiness=${'$'}previous" >/dev/null
        fi
        awk '${'$'}1 != "/swapfile.moonvpn" {print}' /etc/fstab > /etc/fstab.moonvpn
        install -m 644 /etc/fstab.moonvpn /etc/fstab; rm -f /etc/fstab.moonvpn
        ${statusCommand()}
    """.trimIndent()

    private fun parseStatus(output: String): SwapStatus? {
        fun value(prefix: String) = output.lineSequence().lastOrNull { it.startsWith(prefix) }
            ?.substringAfter(prefix)?.trim()?.toLongOrNull()
        return SwapStatus(
            totalBytes = value("MOON_SWAP_TOTAL=") ?: return null,
            freeBytes = value("MOON_SWAP_FREE=") ?: return null,
            managedBytes = value("MOON_SWAP_MANAGED=") ?: return null,
            managedActive = value("MOON_SWAP_ACTIVE=") == 1L,
            swappiness = value("MOON_SWAP_SWAPPINESS=")?.toInt() ?: return null
        )
    }

    private companion object {
        const val OPTIMIZED_SWAPPINESS = 10
    }
}
