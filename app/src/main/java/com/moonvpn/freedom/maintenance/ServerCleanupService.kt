package com.moonvpn.freedom.maintenance

import com.moonvpn.freedom.data.license.LicenseRepository
import com.moonvpn.freedom.data.model.ServerInfo
import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.server.ServerConnectionInfo

data class ServerCleanupResult(val success: Boolean, val message: String, val details: String = "")

/** Removes only application stacks managed by MoonVPN, preserving the OS and remote access. */
class ServerCleanupService(
    private val executor: SshCommandExecutor = SshCommandExecutor()
) {
    fun confirmationPhrase(server: ServerInfo) = "ERASE ${server.ip}"

    suspend fun clean(server: ServerInfo, typedConfirmation: String): ServerCleanupResult {
        require(LicenseRepository.isPlus()) { "An active Plus license is required." }
        require(typedConfirmation == confirmationPhrase(server)) {
            "The destructive-operation confirmation does not match."
        }
        val connection = ServerConnectionInfo(
            host = server.ip, port = server.sshPort, username = server.sshUsername,
            password = server.sshPassword, domain = server.domain
        )
        val result = executor.executeDetailedAsRoot(
            connection,
            """
                set -euo pipefail
                # Stop only known panel services/containers. Never remove SSH,
                # Docker, firewall packages, network configuration or the OS.
                for service in marzban marzneshin x-ui hiddify-panel pg-node-service; do
                  systemctl disable --now "${'$'}service" 2>/dev/null || true
                done
                for container in marzban-marzban-1 pasarguard-pasarguard-1 node \
                  marzneshin marznode x-ui remnawave remnanode; do
                  docker rm -f "${'$'}container" >/dev/null 2>&1 || true
                done
                for compose_dir in /opt/marzban /opt/pasarguard /opt/pg-node \
                  /etc/opt/marzneshin /opt/hiddify-manager /opt/hiddify-config \
                  /opt/remnawave /opt/remnanode; do
                  if [ -f "${'$'}compose_dir/docker-compose.yml" ]; then
                    (cd "${'$'}compose_dir" && docker compose down --remove-orphans) \
                      >/dev/null 2>&1 || true
                  fi
                done
                rm -rf -- /opt/marzban /var/lib/marzban \
                  /opt/pasarguard /var/lib/pasarguard /opt/pg-node /var/lib/pg-node \
                  /etc/opt/marzneshin /var/lib/marzneshin /var/lib/marznode \
                  /opt/hiddify-manager /opt/hiddify-config /opt/remnawave /opt/remnanode \
                  /etc/x-ui /usr/local/x-ui
                rm -f -- /usr/local/bin/marzban /usr/local/bin/marzneshin \
                  /usr/local/bin/pasarguard /usr/local/bin/pg-node /usr/local/bin/x-ui
                rm -f -- /etc/nginx/sites-enabled/moonvpn-* \
                  /etc/nginx/sites-available/moonvpn-* \
                  /etc/nginx/sites-enabled/marzban* /etc/nginx/sites-available/marzban* \
                  /etc/nginx/sites-enabled/pasarguard* /etc/nginx/sites-available/pasarguard* \
                  /etc/nginx/sites-enabled/marzneshin* /etc/nginx/sites-available/marzneshin*
                # A stock/default nginx site is not user content. Stop nginx
                # only when no unrelated enabled virtual host remains.
                unrelated=${'$'}(find /etc/nginx/sites-enabled -maxdepth 1 \
                  \( -type f -o -type l \) ! -name default -printf '%f\n' 2>/dev/null || true)
                if [ -z "${'$'}unrelated" ]; then
                  rm -f -- /etc/nginx/sites-enabled/default
                  systemctl disable --now nginx 2>/dev/null || true
                else
                  nginx -t >/dev/null 2>&1 && systemctl reload nginx || true
                fi
                if ss -lntup | grep -Eq ':(1234|3000|3001|6767|62050|62051|62052|8000|8100|1080|2080)\\b'; then
                  echo 'A managed port is still occupied after cleanup.' >&2
                  exit 1
                fi
                echo MOONVPN_CLEANUP_COMPLETE
            """.trimIndent(),
            timeoutSeconds = 300
        )
        return ServerCleanupResult(
            result.success,
            if (result.success) "Managed panel applications were removed; OS and SSH were preserved."
            else "Cleanup stopped because final verification failed.",
            result.error ?: result.stderr
        )
    }
}
