package com.moonvpn.freedom.installer

import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.server.ServerConnectionInfo

object HiddifyPreflightPolicy {
    const val REQUIRED_OS = "ubuntu"
    const val REQUIRED_VERSION = "22.04"
    const val MIN_MEMORY_KIB = 900_000L
    const val MIN_DISK_KIB = 9_000_000L

    fun validate(
        os: String,
        version: String,
        memoryKiB: Long,
        diskKiB: Long,
        conflictingServices: Boolean
    ): String? = when {
        os.lowercase() != REQUIRED_OS || version != REQUIRED_VERSION ->
            "Hiddify requires a clean Ubuntu 22.04 server."
        memoryKiB < MIN_MEMORY_KIB -> "Hiddify requires at least 1 GB RAM."
        diskKiB < MIN_DISK_KIB -> "Hiddify requires at least 10 GB disk space."
        conflictingServices ->
            "Hiddify requires a dedicated clean server; another panel or web service is active."
        else -> null
    }
}

class HiddifyInstallerAdapter(
    private val executor: SshCommandExecutor = SshCommandExecutor()
) : PanelInstallerAdapter {
    override val panel = PanelType.HIDDIFY

    override suspend fun createBackup(server: ServerConnectionInfo): PanelBackup {
        val result = executor.executeDetailedAsRoot(server, """
            set -eu
            dir=/var/backups/moonvpn; mkdir -p "${'$'}dir"; stamp=${'$'}(date -u +%Y%m%dT%H%M%SZ)
            archive="${'$'}dir/hiddify-${'$'}stamp.tar.gz"; paths=""
            if [ -d /opt/hiddify-manager ]; then paths="${'$'}paths opt/hiddify-manager"; fi
            if [ -d /opt/hiddify-config ]; then paths="${'$'}paths opt/hiddify-config"; fi
            if [ -z "${'$'}paths" ]; then echo NONE; else
              tar -C / -czf "${'$'}archive" ${'$'}paths
              chmod 600 "${'$'}archive"; sha256sum "${'$'}archive" > "${'$'}archive.sha256"
              echo "${'$'}archive"
            fi
        """.trimIndent(), 300)
        check(result.success) {
            listOfNotNull(result.error, result.stderr.ifBlank { null }, result.stdout.ifBlank { null })
                .joinToString("\n")
                .ifBlank { "Could not create the Hiddify backup." }
        }
        val path = result.stdout.lineSequence().map(String::trim)
            .lastOrNull { it == "NONE" || it.startsWith("/var/backups/moonvpn/hiddify-") }
        return PanelBackup(path?.takeUnless { it == "NONE" })
    }

    override suspend fun install(server: ServerConnectionInfo): PanelOperationResult {
        val inspection = executor.executeDetailedAsRoot(server, """
            set -eu
            . /etc/os-release
            memory=${'$'}(awk '/MemTotal/{print ${'$'}2}' /proc/meminfo)
            disk=${'$'}(df -Pk / | awk 'NR==2{print ${'$'}4}')
            conflict=0
            docker ps --format '{{.Names}}' 2>/dev/null | grep -Eq \
              'marzban|pasarguard|marzneshin|x-ui|remnawave|hiddify' && conflict=1 || true
            ss -lnt 2>/dev/null | grep -Eq ':(80|443)[[:space:]]' && conflict=1 || true
            printf 'MOON_PREFLIGHT=%s|%s|%s|%s|%s\n' "${'$'}ID" "${'$'}VERSION_ID" \
              "${'$'}memory" "${'$'}disk" "${'$'}conflict"
        """.trimIndent())
        if (!inspection.success) return PanelOperationResult(false, "Hiddify preflight failed.", inspection.error ?: inspection.stderr)
        val values = inspection.stdout.lineSequence().firstOrNull { it.startsWith("MOON_PREFLIGHT=") }
            ?.substringAfter('=')?.split('|')
            ?: return PanelOperationResult(false, "Hiddify preflight returned no result.")
        val reason = HiddifyPreflightPolicy.validate(
            values[0], values[1], values[2].toLong(), values[3].toLong(), values[4] == "1"
        )
        if (reason != null) return PanelOperationResult(false, reason)

        val result = executor.executeDetailedAsRoot(server, """
            set -euo pipefail
            log=/var/log/moonvpn-hiddify-install.log
            export CREATE_EASYSETUP_LINK=true
            curl -fsSL https://i.hiddify.com/release -o /tmp/hiddify-release.sh
            chmod 700 /tmp/hiddify-release.sh
            if ! timeout 2400 bash /tmp/hiddify-release.sh >"${'$'}log" 2>&1; then
              status=${'$'}?
              tail -n 160 "${'$'}log" >&2 || true
              exit "${'$'}status"
            fi
            rm -f /tmp/hiddify-release.sh
            test -d /opt/hiddify-config
            url=${'$'}(grep -Eo 'https://[^[:space:]"'"'"'<>]+' "${'$'}log" | tail -1 || true)
            [ -n "${'$'}url" ] && printf 'MOON_PANEL_URL=%s\n' "${'$'}url"
        """.trimIndent(), 2_460)
        val url = result.stdout.lineSequence().firstOrNull { it.startsWith("MOON_PANEL_URL=") }
            ?.substringAfter('=')
        return PanelOperationResult(
            result.success,
            if (result.success) "Hiddify was installed on a verified dedicated Ubuntu 22.04 host."
            else "Hiddify installation failed.",
            result.error ?: result.stderr,
            url
        )
    }

    override suspend fun verify(server: ServerConnectionInfo): PanelOperationResult {
        val result = executor.executeDetailedAsRoot(server, """
            set -eu
            test -d /opt/hiddify-config
            (systemctl is-active --quiet hiddify-panel ||
             docker ps --format '{{.Names}}' | grep -qi hiddify ||
             pgrep -af hiddify >/dev/null)
            ss -lnt | grep -Eq ':(80|443)[[:space:]]'
        """.trimIndent(), 120)
        return PanelOperationResult(result.success,
            if (result.success) "Hiddify service and public web ports were verified."
            else "Hiddify verification failed.", result.error ?: result.stderr)
    }

    override suspend fun rollback(server: ServerConnectionInfo, backup: PanelBackup): PanelOperationResult {
        val archive = backup.remoteArchive ?: return PanelOperationResult(
            false, "No previous Hiddify installation existed; automatic destructive uninstall was skipped."
        )
        if (!archive.matches(Regex("^/var/backups/moonvpn/hiddify-[0-9]{8}T[0-9]{6}Z\\.tar\\.gz${'$'}")))
            return PanelOperationResult(false, "Backup path failed validation.")
        val result = executor.executeDetailedAsRoot(server, """
            set -eu; sha256sum -c "$archive.sha256"; tar -C / -xzf "$archive"
            [ -f /opt/hiddify-config/hiddify-panel ] && \
              bash /opt/hiddify-config/hiddify-panel restart || true
        """.trimIndent(), 300)
        return PanelOperationResult(result.success,
            if (result.success) "Previous Hiddify files were restored." else "Hiddify rollback failed.",
            result.error ?: result.stderr)
    }
}
