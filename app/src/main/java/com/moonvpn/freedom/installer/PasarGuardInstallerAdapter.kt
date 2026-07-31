package com.moonvpn.freedom.installer

import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.server.ServerConnectionInfo

/**
 * Installs the current PasarGuard panel in its supported panel + Node layout.
 *
 * TLS is terminated by the reverse proxy. The panel and Node APIs are bound to
 * loopback/private ports and are not exposed as public management endpoints.
 */
class PasarGuardInstallerAdapter(
    private val executor: SshCommandExecutor = SshCommandExecutor()
) : PanelInstallerAdapter {
    override val panel: PanelType = PanelType.PASARGUARD

    override suspend fun createBackup(server: ServerConnectionInfo): PanelBackup {
        val result = executor.executeDetailedAsRoot(
            server,
            """
                set -eu
                backup_dir=/var/backups/moonvpn
                mkdir -p "${'$'}backup_dir"
                stamp=${'$'}(date -u +%Y%m%dT%H%M%SZ)
                archive="${'$'}backup_dir/pasarguard-${'$'}stamp.tar.gz"
                paths=""
                [ -d /opt/pasarguard ] && paths="${'$'}paths opt/pasarguard"
                [ -d /var/lib/pasarguard ] && paths="${'$'}paths var/lib/pasarguard"
                [ -d /opt/pg-node ] && paths="${'$'}paths opt/pg-node"
                [ -d /var/lib/pg-node ] && paths="${'$'}paths var/lib/pg-node"
                if [ -z "${'$'}paths" ]; then
                  echo NONE
                else
                  tar -C / -czf "${'$'}archive" ${'$'}paths
                  chmod 600 "${'$'}archive"
                  sha256sum "${'$'}archive" > "${'$'}archive.sha256"
                  echo "${'$'}archive"
                fi
            """.trimIndent(),
            timeoutSeconds = 180
        )
        check(result.success) { result.error ?: result.stderr }
        val archive = result.stdout.lineSequence().map(String::trim)
            .lastOrNull { it == "NONE" || it.startsWith("/var/backups/moonvpn/") }
        return PanelBackup(archive?.takeUnless { it == "NONE" })
    }

    override suspend fun install(server: ServerConnectionInfo): PanelOperationResult {
        val domain = server.domain?.trim()?.lowercase()
            ?: return PanelOperationResult(false, "A verified domain is required for PasarGuard.")
        val username = server.panelUsername?.trim()
            ?: return PanelOperationResult(false, "A panel username is required.")
        val password = server.panelPassword
            ?: return PanelOperationResult(false, "A panel password is required.")
        if (!validDomain(domain)) {
            return PanelOperationResult(false, "The PasarGuard domain is invalid.")
        }
        if (!validOwnerPassword(password)) {
            return PanelOperationResult(
                false,
                "PasarGuard requires 12+ characters, two lowercase letters, two uppercase letters, two numbers and a symbol."
            )
        }

        val result = executor.executeDetailedAsRoot(
            server = server,
            command = """
                set -eu
                IFS= read -r domain
                IFS= read -r owner_username
                IFS= read -r owner_password
                IFS= read -r server_host
                export MOON_PG_DOMAIN="${'$'}domain"
                export MOON_PG_OWNER="${'$'}owner_username"
                export MOON_PG_PASSWORD="${'$'}owner_password"

                if [ ! -s /opt/pasarguard/docker-compose.yml ] || [ ! -s /opt/pasarguard/.env ]; then
                  curl -fsSL https://github.com/PasarGuard/scripts/raw/main/pasarguard.sh \
                    -o /tmp/moon-pasarguard.sh
                  chmod 700 /tmp/moon-pasarguard.sh
                  # The official installer ends with interactive node/log prompts.
                  # Patch only this temporary copy so Android can run it unattended.
                  python3 - <<'PY_INSTALLER'
                from pathlib import Path
                path = Path("/tmp/moon-pasarguard.sh")
                text = path.read_text(encoding="utf-8")
                replacements = {
                    '    read -p "Do you want to override the previous installation? (y/n) "':
                        '    REPLY="y" # MoonVPN confirmed retry after protected backup',
                    '    read -p "Do you want to install PasarGuard node? (y/n) " install_node_choice':
                        '    install_node_choice="n" # MoonVPN installs and verifies the node separately',
                    '    follow_pasarguard_logs\n':
                        '    : # MoonVPN performs bounded health checks instead of following logs\n',
                }
                for old, new in replacements.items():
                    if old not in text:
                        raise SystemExit("Unsupported PasarGuard installer layout: " + old.strip())
                    text = text.replace(old, new, 1)
                path.write_text(text, encoding="utf-8")
                PY_INSTALLER
                  # SQLite is the official default; SSL is terminated separately.
                  bash /tmp/moon-pasarguard.sh install --no-ssl </dev/null
                  rm -f /tmp/moon-pasarguard.sh
                fi

                # Public URLs must use the user-supplied domain. Never trust a
                # public-IP auto detector on filtered/NATed networks.
                sed -i -E 's|^[#[:space:]]*DASHBOARD_PATH[[:space:]]*=.*|DASHBOARD_PATH = "/pasarguard/"|' /opt/pasarguard/.env
                grep -qE '^[[:space:]]*DASHBOARD_PATH[[:space:]]*=' /opt/pasarguard/.env || \
                  printf '\nDASHBOARD_PATH = "/pasarguard/"\n' >> /opt/pasarguard/.env
                sed -i -E 's|^[#[:space:]]*UVICORN_PORT[[:space:]]*=.*|UVICORN_PORT = 8100|' /opt/pasarguard/.env
                grep -qE '^[[:space:]]*UVICORN_PORT[[:space:]]*=' /opt/pasarguard/.env || \
                  printf 'UVICORN_PORT = 8100\n' >> /opt/pasarguard/.env
                cd /opt/pasarguard
                docker compose up -d
                for n in ${'$'}(seq 1 60); do
                  curl -fsS http://127.0.0.1:8100/ >/dev/null 2>&1 && break
                  sleep 2
                done
                if ! curl -fsS http://127.0.0.1:8100/ >/dev/null; then
                  docker compose logs --tail=80 >&2 || true
                  exit 1
                fi

                node_api_key=""
                if [ -s /opt/pg-node/.env ] && [ -s /var/lib/pg-node/certs/ssl_cert.pem ]; then
                  node_api_key=${'$'}(grep -E '^[[:space:]]*API_KEY[[:space:]]*=' /opt/pg-node/.env | \
                    head -n1 | sed -E 's/^[^=]*=[[:space:]]*//;s/["[:space:]]//g')
                  printf '%s' "${'$'}node_api_key" | grep -Eq \
                    '^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}${'$'}' || \
                    node_api_key=""
                fi
                if [ -z "${'$'}node_api_key" ]; then
                  systemctl stop pg-node-service 2>/dev/null || true
                  if [ -f /opt/pg-node/docker-compose.yml ]; then
                    (cd /opt/pg-node && docker compose down) >/dev/null 2>&1 || true
                  fi
                  node_api_key=${'$'}(cat /proc/sys/kernel/random/uuid)
                  curl -fsSL https://raw.githubusercontent.com/PasarGuard/scripts/main/pg-node.sh \
                    -o /tmp/moon-pg-node.sh
                  chmod 700 /tmp/moon-pg-node.sh
                  bash /tmp/moon-pg-node.sh install -y --override \
                    --api-key "${'$'}node_api_key" \
                    --use-rest \
                    --service-port 62050 \
                    --api-port 62051 \
                    --self-signed \
                    --install-service \
                    --san-entries "${'$'}domain,${'$'}server_host,127.0.0.1,localhost"
                  rm -f /tmp/moon-pg-node.sh
                fi
                install -d -m 700 /var/lib/pasarguard
                printf '%s' "${'$'}node_api_key" \
                  > /var/lib/pasarguard/moonvpn-node-api-key
                chmod 600 /var/lib/pasarguard/moonvpn-node-api-key

                # Current PasarGuard creates one-time owner keys via its CLI,
                # not through the removed /api/setup/temp-key endpoint.
                if command -v pasarguard >/dev/null 2>&1; then
                  setup_output=${'$'}(NO_COLOR=1 TERM=dumb pasarguard cli generate-temp-key)
                else
                  setup_output=${'$'}(NO_COLOR=1 TERM=dumb docker compose -f /opt/pasarguard/docker-compose.yml \
                    exec -T pasarguard pasarguard-cli generate-temp-key)
                fi
                setup_key=${'$'}(printf '%s\n' "${'$'}setup_output" | \
                  grep -Eo '[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}' | head -n1)
                test -n "${'$'}setup_key"
                export MOON_PG_SETUP_KEY="${'$'}setup_key"

                # Owner creation and subscription URL configuration use JSON
                # encoding in Python so credentials cannot break shell syntax.
                python3 - <<'PY'
                import json, os, urllib.error, urllib.parse, urllib.request
                base = "http://127.0.0.1:8100"
                def request(path, data=None, token=None, form=False, method=None):
                    headers = {}
                    if data is not None:
                        if form:
                            body = urllib.parse.urlencode(data).encode()
                            headers["Content-Type"] = "application/x-www-form-urlencoded"
                        else:
                            body = json.dumps(data).encode()
                            headers["Content-Type"] = "application/json"
                    else:
                        body = None
                    if token:
                        headers["Authorization"] = "Bearer " + token
                    req = urllib.request.Request(base + path, data=body, headers=headers,
                                                 method=method or ("POST" if data is not None else "GET"))
                    with urllib.request.urlopen(req, timeout=20) as response:
                        return json.load(response)
                owner = os.environ["MOON_PG_OWNER"]
                password = os.environ["MOON_PG_PASSWORD"]
                try:
                    token = request("/api/admin/token",
                                    {"username": owner, "password": password}, form=True)["access_token"]
                except Exception:
                    key = os.environ["MOON_PG_SETUP_KEY"]
                    payload = {"key": key, "username": owner, "password": password}
                    try:
                        request("/api/setup/owner", payload)
                    except urllib.error.HTTPError as error:
                        if error.code != 409:
                            raise
                        request("/api/setup/owner", {"key": key, "password": password}, method="PATCH")
                    token = request("/api/admin/token",
                                    {"username": owner, "password": password}, form=True)["access_token"]
                settings = request("/api/settings", token=token)
                settings["subscription"]["url_prefix"] = "https://" + os.environ["MOON_PG_DOMAIN"]
                req = urllib.request.Request(
                    base + "/api/settings", data=json.dumps(settings).encode(),
                    headers={"Content-Type": "application/json", "Authorization": "Bearer " + token},
                    method="PUT")
                urllib.request.urlopen(req, timeout=20).read()

                # Register the locally installed Node. Its API key remains in a
                # root-only file and is never returned in application logs.
                cert = open("/var/lib/pg-node/certs/ssl_cert.pem", encoding="utf-8").read()
                api_key = open("/var/lib/pasarguard/moonvpn-node-api-key",
                               encoding="utf-8").read().strip()
                node = {
                    "name": "Moon Local Node", "address": "127.0.0.1",
                    "port": 62050, "api_port": 62051,
                    "usage_coefficient": 1.0, "connection_type": "rest",
                    "server_ca": cert, "keep_alive": 60, "core_config_id": 1,
                    "api_key": api_key, "data_limit": 0,
                    "data_limit_reset_strategy": "no_reset", "reset_time": -1,
                    "default_timeout": 10, "internal_timeout": 15, "proxy_url": ""
                }
                req = urllib.request.Request(
                    base + "/api/node", data=json.dumps(node).encode(),
                    headers={"Content-Type": "application/json", "Authorization": "Bearer " + token},
                    method="POST")
                try:
                    urllib.request.urlopen(req, timeout=20).read()
                except urllib.error.HTTPError as error:
                    if error.code != 409:
                        raise
                PY
            """.trimIndent(),
            timeoutSeconds = 1_200,
            standardInput = "$domain\n$username\n$password\n${server.host}\n"
        )
        return PanelOperationResult(
            result.success,
            if (result.success) {
                "PasarGuard panel installed and its owner and public subscription URL were configured."
            } else {
                "PasarGuard installation or owner configuration failed."
            },
            result.error ?: result.stderr
        )
    }

    override suspend fun verify(server: ServerConnectionInfo): PanelOperationResult {
        val result = executor.executeDetailedAsRoot(
            server,
            """
                set -eu
                test -f /opt/pasarguard/.env
                test -f /var/lib/pasarguard/db.sqlite3
                docker inspect -f '{{.State.Running}}' pasarguard-pasarguard-1 | grep -qx true
                curl -fsS http://127.0.0.1:8100/ >/dev/null
                python3 - <<'PY'
                import sqlite3
                db = sqlite3.connect("/var/lib/pasarguard/db.sqlite3")
                required = {"admins", "users", "groups", "core_configs", "settings"}
                actual = {r[0] for r in db.execute(
                    "select name from sqlite_master where type='table'")}
                assert required <= actual
                assert db.execute("select count(*) from admins").fetchone()[0] > 0
                PY
            """.trimIndent()
        )
        return PanelOperationResult(
            result.success,
            if (result.success) "PasarGuard panel, database and owner were verified."
            else "PasarGuard verification failed.",
            result.error ?: result.stderr
        )
    }

    override suspend fun rollback(
        server: ServerConnectionInfo,
        backup: PanelBackup
    ): PanelOperationResult {
        val archive = backup.remoteArchive
            ?: return PanelOperationResult(false, "No PasarGuard backup is available.")
        if (!archive.matches(
                Regex("^/var/backups/moonvpn/pasarguard-[0-9]{8}T[0-9]{6}Z\\.tar\\.gz$")
            )
        ) {
            return PanelOperationResult(false, "Backup archive path failed validation.")
        }
        val result = executor.executeDetailedAsRoot(
            server,
            """
                set -eu
                test -f "$archive"
                sha256sum -c "$archive.sha256"
                cd /opt/pasarguard 2>/dev/null && docker compose down || true
                tar -C / -xzf "$archive"
                cd /opt/pasarguard && docker compose up -d
                systemctl restart pg-node-service 2>/dev/null || true
            """.trimIndent(),
            timeoutSeconds = 300
        )
        return PanelOperationResult(
            result.success,
            if (result.success) "The previous PasarGuard installation was restored."
            else "PasarGuard rollback failed; the archive was preserved.",
            result.error ?: result.stderr
        )
    }

    internal fun validOwnerPassword(value: String): Boolean =
        value.length >= 12 &&
            value.count(Char::isLowerCase) >= 2 &&
            value.count(Char::isUpperCase) >= 2 &&
            value.count(Char::isDigit) >= 2 &&
            value.any { it in "!@#${'$'}%^&*()-_=+[]{}|;:,.<>?/~`" } &&
            '"' !in value &&
            value.toByteArray().size <= 72

    private fun validDomain(value: String): Boolean =
        value.length in 4..253 &&
            value.matches(Regex("^(?=.{4,253}${'$'})([a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,63}${'$'}"))
}
