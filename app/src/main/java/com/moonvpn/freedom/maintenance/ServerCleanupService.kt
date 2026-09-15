package com.moonvpn.freedom.maintenance

import com.moonvpn.freedom.data.license.LicenseRepository
import com.moonvpn.freedom.data.model.ServerInfo
import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.server.ServerConnectionInfo

data class ServerCleanupResult(val success: Boolean, val message: String, val details: String = "")

/** Removes only application stacks managed by MoonGate, preserving the OS and remote access. */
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
                before_kb=${'$'}(df -Pk / | awk 'NR==2 {print ${'$'}4}')
                for service in marzban marzneshin x-ui hiddify-panel pg-node-service \
                  pg-node-wg-service moonvpn-relay-forward wg-quick@moonrelay; do
                  systemctl disable --now "${'$'}service" 2>/dev/null || true
                done
                for container in marzban-marzban-1 pasarguard-pasarguard-1 node \
                  pg-node-wg marzneshin marznode x-ui remnawave remnanode; do
                  docker rm -f "${'$'}container" >/dev/null 2>&1 || true
                done
                for compose_dir in /opt/marzban /opt/pasarguard /opt/pg-node /opt/pg-node-wg \
                  /etc/opt/marzneshin /opt/hiddify-manager /opt/hiddify-config \
                  /opt/remnawave /opt/remnanode; do
                  if [ -f "${'$'}compose_dir/docker-compose.yml" ]; then
                    (cd "${'$'}compose_dir" && docker compose down --volumes --remove-orphans) \
                      >/dev/null 2>&1 || true
                  fi
                done
                # Remove any remaining containers carrying an exact managed image name.
                docker ps -a --format '{{.ID}} {{.Image}}' 2>/dev/null | awk \
                  '${'$'}2 ~ /^(pasarguard\/(panel|node)|ghcr.io\/gozargah\/marzban|remnawave\/)/ {print ${'$'}1}' | \
                  xargs -r docker rm -f >/dev/null 2>&1 || true
                # Revoke only ports recorded by MoonGate before deleting its state file.
                if [ -s /var/lib/moonvpn/pasarguard-provisioning.json ]; then
                  python3 - <<'PY_CLEANUP_PORTS' > /tmp/moonvpn-cleanup-ports
                import json
                state = json.load(open(
                    "/var/lib/moonvpn/pasarguard-provisioning.json", encoding="utf-8"))
                for inbound in state.get("inbounds") or []:
                    for transport in inbound.get("transport", "").split(","):
                        if transport in ("tcp", "udp"):
                            print(f"{inbound['port']}|{transport}")
                PY_CLEANUP_PORTS
                  while IFS='|' read -r managed_port managed_transport; do
                    if command -v ufw >/dev/null 2>&1; then
                      ufw --force delete allow "${'$'}managed_port/${'$'}managed_transport" \
                        >/dev/null 2>&1 || true
                    fi
                    if command -v firewall-cmd >/dev/null 2>&1; then
                      firewall-cmd --permanent \
                        --remove-port="${'$'}managed_port/${'$'}managed_transport" \
                        >/dev/null 2>&1 || true
                    fi
                  done < /tmp/moonvpn-cleanup-ports
                  rm -f /tmp/moonvpn-cleanup-ports
                fi
                if command -v ufw >/dev/null 2>&1; then
                  ufw --force delete allow 51820/udp >/dev/null 2>&1 || true
                fi
                # Remove active selective Relay chains without touching unrelated rules.
                while iptables -t nat -C PREROUTING -j MOONVPN_RELAY_NAT 2>/dev/null; do
                  iptables -t nat -D PREROUTING -j MOONVPN_RELAY_NAT
                done
                while iptables -C FORWARD -j MOONVPN_RELAY_FWD 2>/dev/null; do
                  iptables -D FORWARD -j MOONVPN_RELAY_FWD
                done
                iptables -t nat -F MOONVPN_RELAY_NAT 2>/dev/null || true
                iptables -t nat -X MOONVPN_RELAY_NAT 2>/dev/null || true
                iptables -F MOONVPN_RELAY_FWD 2>/dev/null || true
                iptables -X MOONVPN_RELAY_FWD 2>/dev/null || true
                rm -rf -- /opt/marzban /var/lib/marzban \
                  /opt/pasarguard /var/lib/pasarguard /opt/pg-node /var/lib/pg-node \
                  /opt/pg-node-wg /var/lib/pg-node-wg /var/lib/moonvpn \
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
                rm -f -- /etc/systemd/system/pg-node-service.service \
                  /etc/systemd/system/pg-node-wg-service.service \
                  /etc/systemd/system/moonvpn-relay-forward.service \
                  /usr/local/sbin/moonvpn-relay-forward \
                  /etc/wireguard/moonrelay.conf /etc/wireguard/moonrelay.key \
                  /etc/sysctl.d/99-moonvpn-relay.conf
                systemctl daemon-reload
                # Images are application files too; remove only exact managed repositories.
                docker images --format '{{.Repository}} {{.ID}}' 2>/dev/null | awk \
                  '${'$'}1 ~ /^(pasarguard\/(panel|node)|ghcr.io\/gozargah\/marzban|remnawave\/)/ {print ${'$'}2}' | \
                  sort -u | xargs -r docker image rm -f >/dev/null 2>&1 || true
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
                for removed_path in /opt/pasarguard /var/lib/pasarguard /opt/pg-node \
                  /var/lib/pg-node /opt/pg-node-wg /var/lib/pg-node-wg /var/lib/moonvpn; do
                  if [ -e "${'$'}removed_path" ]; then
                    echo "Managed path still exists: ${'$'}removed_path" >&2
                    exit 1
                  fi
                done
                if docker ps -a --format '{{.Image}}' 2>/dev/null | grep -Eq \
                  '^(pasarguard/(panel|node)|ghcr.io/gozargah/marzban|remnawave/)'; then
                  echo 'A managed panel container still exists after cleanup.' >&2
                  exit 1
                fi
                after_kb=${'$'}(df -Pk / | awk 'NR==2 {print ${'$'}4}')
                freed_kb=${'$'}((after_kb - before_kb))
                echo "MOONVPN_CLEANUP_FREED_KB=${'$'}freed_kb"
                echo MOONVPN_CLEANUP_COMPLETE
            """.trimIndent(),
            timeoutSeconds = 300
        )
        return ServerCleanupResult(
            result.success,
            if (result.success) "Cleanup was verified: managed panel applications were removed; OS and SSH were preserved."
            else "Cleanup stopped because final verification failed.",
            if (result.success) {
                result.stdout.lineSequence()
                    .map(String::trim)
                    .filter { it.startsWith("MOONVPN_CLEANUP_") }
                    .joinToString("\n")
            } else {
                listOfNotNull(result.error, result.stderr.takeIf(String::isNotBlank))
                    .joinToString("\n")
            }
        )
    }
}
