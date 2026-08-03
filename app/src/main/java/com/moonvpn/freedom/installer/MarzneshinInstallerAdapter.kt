package com.moonvpn.freedom.installer

import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import java.nio.charset.StandardCharsets
import android.util.Base64

class MarzneshinInstallerAdapter(
    private val executor: SshCommandExecutor = SshCommandExecutor()
) : PanelInstallerAdapter {
    override val panel = PanelType.MARZNESHIN

    override suspend fun createBackup(server: ServerConnectionInfo): PanelBackup {
        val result = executor.executeDetailedAsRoot(server, """
            set -eu
            dir=/var/backups/moonvpn; mkdir -p "${'$'}dir"; stamp=${'$'}(date -u +%Y%m%dT%H%M%SZ)
            archive="${'$'}dir/marzneshin-${'$'}stamp.tar.gz"; paths=""
            [ -d /etc/opt/marzneshin ] && paths="${'$'}paths etc/opt/marzneshin"
            [ -d /var/lib/marzneshin ] && paths="${'$'}paths var/lib/marzneshin"
            [ -d /var/lib/marznode ] && paths="${'$'}paths var/lib/marznode"
            if [ -z "${'$'}paths" ]; then echo NONE; else
              tar -C / -czf "${'$'}archive" ${'$'}paths; chmod 600 "${'$'}archive"
              sha256sum "${'$'}archive" > "${'$'}archive.sha256"; echo "${'$'}archive"
            fi
        """.trimIndent(), 300)
        check(result.success) { result.error ?: result.stderr }
        val path = result.stdout.lineSequence().map(String::trim)
            .lastOrNull { it == "NONE" || it.startsWith("/var/backups/moonvpn/marzneshin-") }
        return PanelBackup(path?.takeUnless { it == "NONE" })
    }

    override suspend fun install(server: ServerConnectionInfo): PanelOperationResult {
        val domain = server.domain?.trim()?.lowercase()?.takeIf(String::isNotBlank)
            ?: return PanelOperationResult(false, "A panel domain is required.")
        val admin = server.panelUsername?.takeIf(String::isNotBlank)
            ?: return PanelOperationResult(false, "Panel username is required.")
        val password = server.panelPassword?.takeIf(String::isNotBlank)
            ?: return PanelOperationResult(false, "Panel password is required.")
        val domain64 = encode(domain)
        val admin64 = encode(admin)
        val password64 = encode(password)
        val result = executor.executeDetailedAsRoot(server, """
            set -euo pipefail
            domain=${'$'}(printf '%s' '$domain64' | base64 -d)
            admin=${'$'}(printf '%s' '$admin64' | base64 -d)
            password=${'$'}(printf '%s' '$password64' | base64 -d)
            curl -fsSL https://github.com/marzneshin/Marzneshin/raw/master/script.sh -o /tmp/marzneshin.sh
            chmod 700 /tmp/marzneshin.sh
            setsid bash /tmp/marzneshin.sh install > /var/log/moonvpn-marzneshin-install.log 2>&1 & pid=${'$'}!
            for n in ${'$'}(seq 1 180); do
              [ -f /etc/opt/marzneshin/.env ] && { kill -TERM -- -${'$'}pid 2>/dev/null || true; break; }
              kill -0 ${'$'}pid 2>/dev/null || { wait ${'$'}pid; exit ${'$'}?; }; sleep 5
            done
            sed -i 's/^UVICORN_PORT=.*/UVICORN_PORT=8200/' /etc/opt/marzneshin/.env
            grep -q '^SUBSCRIPTION_URL_PREFIX=' /etc/opt/marzneshin/.env &&
              sed -i "s|^SUBSCRIPTION_URL_PREFIX=.*|SUBSCRIPTION_URL_PREFIX=https://${'$'}domain|" /etc/opt/marzneshin/.env ||
              echo "SUBSCRIPTION_URL_PREFIX=https://${'$'}domain" >> /etc/opt/marzneshin/.env
            cd /etc/opt/marzneshin; docker compose up -d
            for n in ${'$'}(seq 1 90); do curl -fsS http://127.0.0.1:8200/dashboard/ >/dev/null 2>&1 && break; sleep 2; done
            if ! docker compose exec -T -e CLI_PROG_NAME=marzneshin marzneshin \
              /app/marzneshin-cli.py admin list -u "${'$'}admin" | grep -q "${'$'}admin"; then
              docker compose exec -T -e SUDO_USERNAME="${'$'}admin" \
                -e SUDO_PASSWORD="${'$'}password" -e CLI_PROG_NAME=marzneshin \
                marzneshin /app/marzneshin-cli.py admin import-from-env -y
            fi
            token=${'$'}(curl -fsS --data-urlencode "username=${'$'}admin" \
              --data-urlencode "password=${'$'}password" \
              http://127.0.0.1:8200/api/admins/token | python3 -c \
              'import json,sys; print(json.load(sys.stdin)["access_token"])')
            test -n "${'$'}token"
        """.trimIndent(), 1_200)
        return PanelOperationResult(result.success,
            if (result.success) "Marzneshin panel, local Marznode and administrator were installed."
            else "Marzneshin installation failed.", result.error ?: result.stderr)
    }

    override suspend fun verify(server: ServerConnectionInfo): PanelOperationResult {
        val result = executor.executeDetailedAsRoot(server, """
            set -eu
            test -f /etc/opt/marzneshin/.env; test -f /var/lib/marzneshin/db.sqlite3
            cd /etc/opt/marzneshin
            test "${'$'}(docker inspect -f '{{.State.Running}}' marzneshin-marzneshin-1)" = true
            test "${'$'}(docker inspect -f '{{.State.Running}}' marzneshin-marznode-1)" = true
            curl -fsS http://127.0.0.1:8200/dashboard/ >/dev/null
            ss -lnt | grep -q ':2086 '
        """.trimIndent(), 120)
        return PanelOperationResult(result.success,
            if (result.success) "Marzneshin, Marznode, dashboard and sample inbound were verified."
            else "Marzneshin verification failed.", result.error ?: result.stderr)
    }

    override suspend fun rollback(server: ServerConnectionInfo, backup: PanelBackup): PanelOperationResult {
        val archive = backup.remoteArchive ?: return PanelOperationResult(false, "No backup is available.")
        if (!archive.matches(Regex("^/var/backups/moonvpn/marzneshin-[0-9]{8}T[0-9]{6}Z\\.tar\\.gz${'$'}")))
            return PanelOperationResult(false, "Backup path failed validation.")
        val result = executor.executeDetailedAsRoot(server, """
            set -eu; sha256sum -c "$archive.sha256"
            cd /etc/opt/marzneshin 2>/dev/null && docker compose down || true
            tar -C / -xzf "$archive"
            cd /etc/opt/marzneshin && docker compose up -d
        """.trimIndent(), 300)
        return PanelOperationResult(result.success,
            if (result.success) "Previous Marzneshin state was restored." else "Rollback failed.",
            result.error ?: result.stderr)
    }

    private fun encode(value: String): String = Base64.encodeToString(
        value.toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP
    )
}
