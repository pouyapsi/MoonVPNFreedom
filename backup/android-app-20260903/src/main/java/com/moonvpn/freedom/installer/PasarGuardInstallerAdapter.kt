package com.moonvpn.freedom.installer

import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.network.SshCommandResult
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.installer.panels.pasarguard.PasarGuardMigrationRecovery
import com.moonvpn.freedom.provisioning.InboundChoice
import com.moonvpn.freedom.provisioning.TunnelProtocol
import com.moonvpn.freedom.provisioning.SecurePortAllocator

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
                [ -f /etc/nginx/sites-available/moonvpn-pasarguard.conf ] && \
                  paths="${'$'}paths etc/nginx/sites-available/moonvpn-pasarguard.conf"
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

    override suspend fun install(server: ServerConnectionInfo): PanelOperationResult =
        install(
            server,
            listOf(
                InboundChoice(
                    TunnelProtocol.VLESS_REALITY,
                    SecurePortAllocator.allocate(1, emptySet()).single()
                )
            )
        )

    override suspend fun install(
        server: ServerConnectionInfo,
        requestedInbounds: List<InboundChoice>
    ): PanelOperationResult {
        val domain = server.domain?.trim()?.lowercase()
            ?: return PanelOperationResult(false, "A verified domain is required for PasarGuard.")
        val username = server.panelUsername?.trim()
            ?: return PanelOperationResult(false, "A panel username is required.")
        val password = server.panelPassword
            ?: return PanelOperationResult(false, "A panel password is required.")
        val email = server.email?.trim()
            ?: return PanelOperationResult(false, "A valid email is required to issue the TLS certificate.")
        if (!validDomain(domain)) {
            return PanelOperationResult(false, "The PasarGuard domain is invalid.")
        }
        if (!validEmail(email)) {
            return PanelOperationResult(false, "The PasarGuard TLS email is invalid.")
        }
        if (!validOwnerPassword(password)) {
            return PanelOperationResult(
                false,
                "PasarGuard requires 12+ characters, two lowercase letters, two uppercase letters, two numbers and a symbol."
            )
        }
        val effectiveInbounds = requestedInbounds.ifEmpty {
            listOf(
                InboundChoice(
                    TunnelProtocol.VLESS_REALITY,
                    SecurePortAllocator.allocate(1, emptySet()).single()
                )
            )
        }
        val supportedProtocols = setOf(
            TunnelProtocol.VLESS_REALITY,
            TunnelProtocol.VLESS_XHTTP,
            TunnelProtocol.VLESS_GRPC,
            TunnelProtocol.VMESS_WEBSOCKET,
            TunnelProtocol.TROJAN_TLS,
            TunnelProtocol.SHADOWSOCKS_2022,
            TunnelProtocol.HYSTERIA2,
            TunnelProtocol.WIREGUARD
        )
        if (effectiveInbounds.any { it.protocol !in supportedProtocols }) {
            return PanelOperationResult(false, "One or more selected inbounds are not supported by PasarGuard.")
        }
        if (effectiveInbounds.map(InboundChoice::protocol).distinct().size != effectiveInbounds.size ||
            effectiveInbounds.map(InboundChoice::port).distinct().size != effectiveInbounds.size ||
            effectiveInbounds.any { it.port !in 1024..65535 }
        ) {
            return PanelOperationResult(false, "Selected inbound types or ports are invalid or duplicated.")
        }
        val inboundSpec = effectiveInbounds.joinToString(",") {
            "${it.protocol.name}:${it.port}"
        }

        val result = executor.executeDetailedAsRoot(
            server = server,
            command = """
                set -eu
                install -d -m 755 /run/lock
                exec 8>/run/lock/moonvpn-pasarguard-install.lock
                if ! flock -n 8; then
                  printf 'Another PasarGuard install/resume is still running; waiting for its protected database migration to finish.\n' >&2
                  flock -w 600 8 || {
                    printf 'The previous PasarGuard workflow did not release its lock within 10 minutes.\n' >&2
                    exit 75
                  }
                fi
                moon_stage="initialization"
                trap 'moon_code=${'$'}?; printf "MoonVPN stage %s failed (exit %s, line %s).\n" \
                  "${'$'}moon_stage" "${'$'}moon_code" "${'$'}LINENO" >&2' ERR
                IFS= read -r domain
                IFS= read -r owner_username
                IFS= read -r owner_password
                IFS= read -r server_host
                IFS= read -r acme_email
                IFS= read -r inbound_spec
                export MOON_PG_DOMAIN="${'$'}domain"
                export MOON_PG_OWNER="${'$'}owner_username"
                export MOON_PG_PASSWORD="${'$'}owner_password"
                export MOON_PG_INBOUND_SPEC="${'$'}inbound_spec"

                ${PasarGuardMigrationRecovery.shellFunction.prependIndent("                ")}

                moon_stage="panel installation"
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
                  # The official installer may leave a recoverable Alembic batch table when
                  # mobile SSH is interrupted. Preserve its output, then repair only that
                  # verified temporary state below before resuming.
                  bash /tmp/moon-pasarguard.sh install --no-ssl </dev/null || true
                  rm -f /tmp/moon-pasarguard.sh
                fi

                moon_stage="database migration recovery"
                cd /opt/pasarguard
                docker compose down >/dev/null 2>&1 || true
                repair_interrupted_sqlite_migration

                # Public URLs must use the user-supplied domain. Never trust a
                # public-IP auto detector on filtered/NATed networks.
                moon_stage="panel runtime configuration"
                sed -i -E 's|^[#[:space:]]*DASHBOARD_PATH[[:space:]]*=.*|DASHBOARD_PATH = "/pasarguard/"|' /opt/pasarguard/.env
                grep -qE '^[[:space:]]*DASHBOARD_PATH[[:space:]]*=' /opt/pasarguard/.env || \
                  printf '\nDASHBOARD_PATH = "/pasarguard/"\n' >> /opt/pasarguard/.env
                sed -i -E 's|^[#[:space:]]*UVICORN_PORT[[:space:]]*=.*|UVICORN_PORT = 8100|' /opt/pasarguard/.env
                grep -qE '^[[:space:]]*UVICORN_PORT[[:space:]]*=' /opt/pasarguard/.env || \
                  printf 'UVICORN_PORT = 8100\n' >> /opt/pasarguard/.env
                cd /opt/pasarguard
                docker compose up -d
                moon_stage="panel health check"
                # A fresh database may restart the container several times
                # while Alembic finishes. Treat that as pending, not failure.
                for n in ${'$'}(seq 1 180); do
                  curl -fsS http://127.0.0.1:8100/ >/dev/null 2>&1 && break
                  sleep 2
                done
                if ! curl -fsS http://127.0.0.1:8100/ >/dev/null; then
                  docker compose logs --tail=80 >&2 || true
                  exit 1
                fi

                moon_stage="main Node recovery"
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

                # Native WireGuard is a separate PasarGuard Core type and
                # therefore needs its own Node process. Install a named second
                # instance only when the user actually selected WireGuard.
                moon_stage="WireGuard Node recovery"
                if printf '%s' "${'$'}inbound_spec" | grep -q 'WIREGUARD:'; then
                  wg_node_key=""
                  if [ -s /opt/pg-node-wg/.env ] && [ -s /var/lib/pg-node-wg/certs/ssl_cert.pem ]; then
                    wg_node_key=${'$'}(grep -E '^[[:space:]]*API_KEY[[:space:]]*=' /opt/pg-node-wg/.env | \
                      head -n1 | sed -E 's/^[^=]*=[[:space:]]*//;s/["[:space:]]//g')
                    printf '%s' "${'$'}wg_node_key" | grep -Eq \
                      '^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}${'$'}' || \
                      wg_node_key=""
                  fi
                  if [ -z "${'$'}wg_node_key" ]; then
                    wg_node_key=${'$'}(cat /proc/sys/kernel/random/uuid)
                    curl -fsSL https://raw.githubusercontent.com/PasarGuard/scripts/main/pg-node.sh \
                      -o /tmp/moon-pg-node-wg.sh
                    chmod 700 /tmp/moon-pg-node-wg.sh
                    bash /tmp/moon-pg-node-wg.sh --name pg-node-wg install -y --override \
                      --api-key "${'$'}wg_node_key" \
                      --use-rest \
                      --service-port 62060 \
                      --api-port 62061 \
                      --self-signed \
                      --install-service \
                      --san-entries "${'$'}domain,${'$'}server_host,127.0.0.1,localhost"
                    rm -f /tmp/moon-pg-node-wg.sh
                  fi
                  printf '%s' "${'$'}wg_node_key" > /var/lib/pasarguard/moonvpn-wg-node-api-key
                  chmod 600 /var/lib/pasarguard/moonvpn-wg-node-api-key
                fi

                # Resume does not need a new one-time key when the saved owner
                # credentials already authenticate. Generate a key only for a
                # first owner or an explicitly requested password recovery.
                moon_stage="owner authentication"
                owner_login_ok=0
                if python3 - <<'PY_OWNER_AUTH'
                import json, os, urllib.parse, urllib.request
                body = urllib.parse.urlencode({
                    "username": os.environ["MOON_PG_OWNER"],
                    "password": os.environ["MOON_PG_PASSWORD"]
                }).encode()
                request = urllib.request.Request(
                    "http://127.0.0.1:8100/api/admin/token",
                    data=body,
                    headers={"Content-Type": "application/x-www-form-urlencoded"},
                    method="POST")
                try:
                    with urllib.request.urlopen(request, timeout=20) as response:
                        result = json.loads(response.read())
                    if not result.get("access_token"):
                        raise SystemExit(1)
                except Exception:
                    raise SystemExit(1)
                PY_OWNER_AUTH
                then
                  owner_login_ok=1
                fi

                setup_key=""
                if [ "${'$'}owner_login_ok" -ne 1 ]; then
                  moon_stage="owner recovery key"
                  if command -v pasarguard >/dev/null 2>&1; then
                    setup_output=${'$'}(NO_COLOR=1 TERM=dumb pasarguard cli generate-temp-key)
                  else
                    setup_output=${'$'}(NO_COLOR=1 TERM=dumb docker compose -f /opt/pasarguard/docker-compose.yml \
                      exec -T pasarguard pasarguard-cli generate-temp-key)
                  fi
                  setup_key=${'$'}(printf '%s\n' "${'$'}setup_output" | \
                    grep -Eo '[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}' | head -n1)
                  if [ -z "${'$'}setup_key" ]; then
                    printf 'PasarGuard did not return a valid owner recovery key.\n' >&2
                    exit 42
                  fi
                fi
                export MOON_PG_SETUP_KEY="${'$'}setup_key"

                # Owner creation and subscription URL configuration use JSON
                # encoding in Python so credentials cannot break shell syntax.
                python3 - <<'PY'
                import json, os, urllib.error, urllib.parse, urllib.request
                base = "http://127.0.0.1:8100"
                class ApiError(RuntimeError):
                    def __init__(self, method, path, code, detail):
                        self.code = code
                        super().__init__(
                            f"PasarGuard API {method} {path} failed "
                            f"with HTTP {code}: {detail}")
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
                    try:
                        with urllib.request.urlopen(req, timeout=20) as response:
                            raw = response.read()
                            return json.loads(raw) if raw else {}
                    except urllib.error.HTTPError as error:
                        detail = error.read().decode("utf-8", errors="replace")[:1000]
                        raise ApiError(req.method, path, error.code, detail) from error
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
                    except ApiError as error:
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

                # PasarGuard itself listens privately on 8100. Expose only the
                # configured dashboard path through a managed HTTPS proxy.
                moon_stage="domain and public HTTPS"
                resolved_ips=${'$'}(getent ahostsv4 "${'$'}domain" | awk '{print ${'$'}1}' | sort -u)
                printf '%s\n' "${'$'}resolved_ips" | grep -Fx "${'$'}server_host" >/dev/null || {
                  echo "The domain does not resolve to this server (${'$'}server_host)." >&2
                  exit 31
                }

                export DEBIAN_FRONTEND=noninteractive
                apt-get update
                apt-get install -y nginx curl socat ca-certificates
                systemctl stop nginx 2>/dev/null || true

                test -x /root/.acme.sh/acme.sh || \
                  curl -fsSL https://get.acme.sh | sh -s email="${'$'}acme_email"
                /root/.acme.sh/acme.sh --set-default-ca --server letsencrypt
                cert_dir="/var/lib/pasarguard/certs"
                install -d -m 700 "${'$'}cert_dir"
                if [ ! -s "${'$'}cert_dir/${'$'}domain.fullchain.pem" ] || \
                   [ ! -s "${'$'}cert_dir/${'$'}domain.key" ]; then
                  if issue_output=$(/root/.acme.sh/acme.sh --issue \
                    --server letsencrypt --standalone -d "${'$'}domain" 2>&1); then
                    issue_status=0
                  else
                    issue_status=${'$'}?
                  fi
                  # acme.sh uses status 2 when an existing order/certificate can still be installed.
                  if [ "${'$'}issue_status" -ne 0 ] && [ "${'$'}issue_status" -ne 2 ]; then
                    printf '%s\n' "${'$'}issue_output" >&2
                    exit "${'$'}issue_status"
                  fi
                  /root/.acme.sh/acme.sh --install-cert -d "${'$'}domain" \
                    --fullchain-file "${'$'}cert_dir/${'$'}domain.fullchain.pem" \
                    --key-file "${'$'}cert_dir/${'$'}domain.key" \
                    --reloadcmd "systemctl reload nginx 2>/dev/null || true"
                fi
                chmod 600 "${'$'}cert_dir/${'$'}domain.key"

                cat > /etc/nginx/sites-available/moonvpn-pasarguard.conf <<NGINX
                server {
                    listen 80;
                    listen [::]:80;
                    server_name ${'$'}domain;
                    location /.well-known/acme-challenge/ { root /var/www/html; }
                    location / { return 301 https://\${'$'}host\${'$'}request_uri; }
                }
                server {
                    listen 443 ssl http2;
                    listen [::]:443 ssl http2;
                    server_name ${'$'}domain;
                    ssl_certificate ${'$'}cert_dir/${'$'}domain.fullchain.pem;
                    ssl_certificate_key ${'$'}cert_dir/${'$'}domain.key;
                    ssl_protocols TLSv1.2 TLSv1.3;
                    location = / { return 302 /pasarguard/; }
                    location / {
                        proxy_pass http://127.0.0.1:8100;
                        proxy_http_version 1.1;
                        proxy_set_header Host \${'$'}host;
                        proxy_set_header X-Real-IP \${'$'}remote_addr;
                        proxy_set_header X-Forwarded-For \${'$'}proxy_add_x_forwarded_for;
                        proxy_set_header X-Forwarded-Proto https;
                        proxy_set_header Upgrade \${'$'}http_upgrade;
                        proxy_set_header Connection "upgrade";
                        proxy_read_timeout 300;
                    }
                }
                NGINX
                rm -f /etc/nginx/sites-enabled/default
                ln -sfn /etc/nginx/sites-available/moonvpn-pasarguard.conf \
                  /etc/nginx/sites-enabled/moonvpn-pasarguard.conf
                nginx -t
                systemctl enable --now nginx

                if command -v ufw >/dev/null 2>&1 && ufw status | grep -q '^Status: active'; then
                  ufw allow 80/tcp comment 'MoonVPN ACME and redirect'
                  ufw allow 443/tcp comment 'MoonVPN PasarGuard HTTPS'
                fi
                if command -v firewall-cmd >/dev/null 2>&1 && systemctl is-active --quiet firewalld; then
                  firewall-cmd --permanent --add-service=http
                  firewall-cmd --permanent --add-service=https
                  firewall-cmd --reload
                fi

                # Do not report success merely because the private container
                # works. Verify the certificate, proxy path and public ports.
                curl -fsS --max-time 20 --resolve "${'$'}domain:443:127.0.0.1" \
                  "https://${'$'}domain/pasarguard/" >/dev/null
                ss -lnt | grep -Eq ':80[[:space:]]'
                ss -lnt | grep -Eq ':443[[:space:]]'

                # Reconcile every inbound selected in Android. The API remains
                # the source of truth for Core, Host, Group and User records.
                moon_stage="Inbound, Host and test-user provisioning"
                python3 - <<'PY_PROVISION'
                import base64, datetime, hashlib, json, os, secrets, socket, ssl, subprocess, time
                import urllib.error, urllib.parse, urllib.request

                base = "http://127.0.0.1:8100"
                domain = os.environ["MOON_PG_DOMAIN"]
                owner = os.environ["MOON_PG_OWNER"]
                password = os.environ["MOON_PG_PASSWORD"]
                group_name = "moon_reality"
                requested = []
                for item in os.environ["MOON_PG_INBOUND_SPEC"].split(","):
                    protocol, raw_port = item.split(":", 1)
                    requested.append((protocol, int(raw_port)))
                if not requested:
                    raise RuntimeError("No inbound was selected")

                tags = {
                    "VLESS_REALITY": "moon-vless-reality",
                    "VLESS_XHTTP": "moon-vless-xhttp",
                    "VLESS_GRPC": "moon-vless-grpc",
                    "VMESS_WEBSOCKET": "moon-vmess-websocket",
                    "TROJAN_TLS": "moon-trojan-tls",
                    "SHADOWSOCKS_2022": "moon-shadowsocks-2022",
                    "HYSTERIA2": "moon-hysteria2",
                    "WIREGUARD": "moon-wg"
                }
                unsupported = [name for name, _ in requested if name not in tags]
                if unsupported:
                    raise RuntimeError("PasarGuard cannot provision: " + ", ".join(unsupported))

                def request(path, data=None, token=None, form=False, method=None, timeout=30):
                    headers = {}
                    body = None
                    if data is not None:
                        if form:
                            body = urllib.parse.urlencode(data).encode()
                            headers["Content-Type"] = "application/x-www-form-urlencoded"
                        else:
                            body = json.dumps(data).encode()
                            headers["Content-Type"] = "application/json"
                    if token:
                        headers["Authorization"] = "Bearer " + token
                    req = urllib.request.Request(base + path, data=body, headers=headers,
                        method=method or ("POST" if data is not None else "GET"))
                    try:
                        with urllib.request.urlopen(req, timeout=timeout) as response:
                            raw = response.read()
                            return json.loads(raw) if raw else {}
                    except urllib.error.HTTPError as error:
                        detail = error.read().decode("utf-8", errors="replace")[:1000]
                        raise RuntimeError(
                            f"PasarGuard API {req.method} {path} failed "
                            f"with HTTP {error.code}: {detail}") from error

                token = request("/api/admin/token", {"username": owner, "password": password},
                    form=True)["access_token"]
                cert_lines = open(f"/var/lib/pasarguard/certs/{domain}.fullchain.pem",
                    encoding="utf-8").read().splitlines()
                key_lines = open(f"/var/lib/pasarguard/certs/{domain}.key",
                    encoding="utf-8").read().splitlines()

                def reality_settings(existing=None):
                    old = ((existing or {}).get("streamSettings") or {}).get("realitySettings") or {}
                    return {
                        "show": False,
                        "target": "www.cloudflare.com:443",
                        "serverNames": ["www.cloudflare.com"],
                        "privateKey": old.get("privateKey") or
                            base64.urlsafe_b64encode(os.urandom(32)).decode().rstrip("="),
                        "shortIds": old.get("shortIds") or [secrets.token_hex(8)],
                        "fingerprint": "chrome"
                    }

                def tls_settings():
                    return {"alpn": ["h2", "http/1.1"], "certificates": [{
                        "certificate": cert_lines, "key": key_lines
                    }]}

                def build_xray_inbound(protocol, port, old):
                    tag = tags[protocol]
                    sniffing = {"enabled": True, "destOverride": ["http", "tls", "quic"]}
                    if protocol == "VLESS_REALITY":
                        return {"tag": tag, "listen": "0.0.0.0", "port": port,
                            "protocol": "vless", "settings": {"clients": [], "decryption": "none"},
                            "streamSettings": {"network": "raw", "security": "reality",
                                "rawSettings": {}, "realitySettings": reality_settings(old)},
                            "sniffing": sniffing}
                    if protocol == "VLESS_XHTTP":
                        return {"tag": tag, "listen": "0.0.0.0", "port": port,
                            "protocol": "vless", "settings": {"clients": [], "decryption": "none"},
                            "streamSettings": {"network": "xhttp", "security": "reality",
                                "xhttpSettings": {"path": "/moon-xhttp"},
                                "realitySettings": reality_settings(old)}, "sniffing": sniffing}
                    if protocol == "VLESS_GRPC":
                        return {"tag": tag, "listen": "0.0.0.0", "port": port,
                            "protocol": "vless", "settings": {"clients": [], "decryption": "none"},
                            "streamSettings": {"network": "grpc", "security": "reality",
                                "grpcSettings": {"serviceName": "moon-grpc"},
                                "realitySettings": reality_settings(old)}, "sniffing": sniffing}
                    if protocol == "VMESS_WEBSOCKET":
                        return {"tag": tag, "listen": "0.0.0.0", "port": port,
                            "protocol": "vmess", "settings": {"clients": []},
                            "streamSettings": {"network": "ws", "security": "tls",
                                "wsSettings": {"path": "/moon-ws"}, "tlsSettings": tls_settings()},
                            "sniffing": sniffing}
                    if protocol == "TROJAN_TLS":
                        return {"tag": tag, "listen": "0.0.0.0", "port": port,
                            "protocol": "trojan", "settings": {"clients": []},
                            "streamSettings": {"network": "raw", "security": "tls",
                                "rawSettings": {}, "tlsSettings": tls_settings()}, "sniffing": sniffing}
                    if protocol == "SHADOWSOCKS_2022":
                        old_password = ((old or {}).get("settings") or {}).get("password")
                        return {"tag": tag, "listen": "0.0.0.0", "port": port,
                            "protocol": "shadowsocks", "settings": {
                                "method": "2022-blake3-aes-128-gcm",
                                "password": old_password or base64.b64encode(os.urandom(16)).decode(),
                                "network": "tcp,udp", "clients": []}}
                    if protocol == "HYSTERIA2":
                        return {"tag": tag, "listen": "0.0.0.0", "port": port,
                            "protocol": "hysteria", "settings": {"version": 2, "clients": []},
                            "streamSettings": {"network": "hysteria", "security": "tls",
                                "hysteriaSettings": {"version": 2}, "tlsSettings": tls_settings()}}
                    raise RuntimeError("Unsupported Xray inbound " + protocol)

                core = request("/api/core/1", token=token)
                config = core.get("config") or {}
                old_inbounds = {item.get("tag"): item for item in config.get("inbounds", [])}
                requested_xray = [(name, port) for name, port in requested if name != "WIREGUARD"]
                managed_tags = set(tags.values()) - {tags["WIREGUARD"]}
                retained = [item for item in config.get("inbounds", []) if item.get("tag") not in managed_tags]
                generated = [build_xray_inbound(name, port, old_inbounds.get(tags[name]))
                    for name, port in requested_xray]
                config["inbounds"] = retained + generated
                config.setdefault("outbounds", [
                    {"protocol": "freedom", "tag": "DIRECT"},
                    {"protocol": "blackhole", "tag": "BLOCK"}
                ])
                config.setdefault("routing", {"rules": [
                    {"type": "field", "ip": ["geoip:private"], "outboundTag": "BLOCK"},
                    {"type": "field", "protocol": ["bittorrent"], "outboundTag": "BLOCK"}
                ]})
                if requested_xray:
                    core = request("/api/core/1?restart_nodes=true", {
                        "name": core.get("name") or "Moon Optimized Inbounds",
                        "type": core.get("type") or "xray",
                        "config": config,
                        "exclude_inbound_tags": list(core.get("exclude_inbound_tags") or []),
                        "fallbacks_inbound_tags": list(core.get("fallbacks_inbound_tags") or [])
                    }, token=token, method="PUT", timeout=90)

                # WireGuard runs on a separately installed named Node instance.
                wg_choice = next(((name, port) for name, port in requested if name == "WIREGUARD"), None)
                if wg_choice:
                    wg_port = wg_choice[1]
                    cores_response = request("/api/cores?limit=100", token=token)
                    cores = cores_response.get("cores", [])
                    wg_core = next((item for item in cores if item.get("name") == "Moon WireGuard"), None)
                    old_wg = (wg_core or {}).get("config") or {}
                    wg_config = {
                        "interface_name": tags["WIREGUARD"],
                        "private_key": old_wg.get("private_key") or
                            base64.b64encode(os.urandom(32)).decode(),
                        "listen_port": wg_port,
                        "address": old_wg.get("address") or ["10.88.0.1/24"]
                    }
                    wg_payload = {"name": "Moon WireGuard", "type": "wg", "config": wg_config,
                        "exclude_inbound_tags": [], "fallbacks_inbound_tags": []}
                    if wg_core is None:
                        wg_core = request("/api/core", wg_payload, token=token)
                    else:
                        wg_core = request(f"/api/core/{wg_core['id']}?restart_nodes=true", wg_payload,
                            token=token, method="PUT", timeout=90)

                    wg_cert = open("/var/lib/pg-node-wg/certs/ssl_cert.pem", encoding="utf-8").read()
                    wg_api_key = open("/var/lib/pasarguard/moonvpn-wg-node-api-key",
                        encoding="utf-8").read().strip()
                    nodes_response = request("/api/nodes?limit=100", token=token)
                    nodes = nodes_response.get("nodes", nodes_response if isinstance(nodes_response, list) else [])
                    wg_node = next((item for item in nodes if item.get("name") == "Moon WireGuard Node"), None)
                    if wg_node is None:
                        request("/api/node", {
                            "name": "Moon WireGuard Node", "address": "127.0.0.1",
                            "port": 62060, "api_port": 62061, "usage_coefficient": 1.0,
                            "connection_type": "rest", "server_ca": wg_cert, "keep_alive": 60,
                            "core_config_id": wg_core["id"], "api_key": wg_api_key,
                            "data_limit": 0, "data_limit_reset_strategy": "no_reset",
                            "reset_time": -1, "default_timeout": 10, "internal_timeout": 15,
                            "proxy_url": ""
                        }, token=token)

                entries = []
                for name, port in requested:
                    transport = "udp" if name in ("HYSTERIA2", "WIREGUARD") else (
                        "tcp,udp" if name == "SHADOWSOCKS_2022" else "tcp")
                    entries.append({"protocol": name, "tag": tags[name], "port": port,
                        "transport": transport})

                # Wait until every selected Core listener is really active.
                endpoint_reachable = False
                for _ in range(75):
                    tcp_table = subprocess.run(["ss", "-lnt"], capture_output=True,
                        text=True, check=False).stdout
                    udp_table = subprocess.run(["ss", "-lnu"], capture_output=True,
                        text=True, check=False).stdout
                    active = True
                    for entry in entries:
                        port_text = f":{entry['port']} "
                        if "tcp" in entry["transport"] and port_text not in tcp_table:
                            active = False
                        if "udp" in entry["transport"] and port_text not in udp_table:
                            active = False
                    if active:
                        endpoint_reachable = True
                        break
                    time.sleep(2)
                if not endpoint_reachable:
                    raise RuntimeError("One or more selected inbound ports did not become active")

                hosts = request("/api/hosts", token=token)
                host_ids = []
                for index, entry in enumerate(entries):
                    host = next((item for item in hosts if item.get("inbound_tag") == entry["tag"]), None)
                    payload = {
                        "remark": "Moon " + entry["protocol"].replace("_", " ").title(),
                        "address": [domain],
                        "inbound_tag": entry["tag"],
                        "port": entry["port"],
                        "sni": [domain] if entry["protocol"] in (
                            "VMESS_WEBSOCKET", "TROJAN_TLS", "HYSTERIA2") else (
                            ["www.cloudflare.com"] if entry["protocol"].startswith("VLESS_") else []),
                        "priority": index + 1,
                        "is_disabled": False
                    }
                    # The API's no-fingerprint enum value is an empty string,
                    # not the enum member name "none". Omit it for WireGuard
                    # and let the server apply its validated default.
                    if entry["protocol"] != "WIREGUARD":
                        payload["fingerprint"] = "chrome"
                    if entry["protocol"] == "WIREGUARD":
                        payload["wireguard_overrides"] = {
                            "allowed_ips": ["0.0.0.0/0"],
                            "mtu": 1280,
                            "keepalive_seconds": 25,
                            "dns": ["1.1.1.1", "8.8.8.8"]
                        }
                    if entry["protocol"] == "HYSTERIA2":
                        # Keep the default Hysteria2 subscription compatible with clients that
                        # do not implement Xray FinalMask. Advanced users can add it later.
                        payload["final_mask_settings"] = None
                    if host is None:
                        host = request("/api/host/", payload, token=token)
                    else:
                        host = request(f"/api/host/{host['id']}", payload, token=token, method="PUT")
                    host_ids.append(host["id"])

                groups_response = request("/api/groups?limit=100", token=token)
                groups = groups_response.get("groups", groups_response if isinstance(groups_response, list) else [])
                group = next((item for item in groups if item.get("name") == group_name), None)
                group_payload = {"name": group_name, "inbound_tags": [item["tag"] for item in entries],
                    "is_disabled": False}
                if group is None:
                    group = request("/api/group", group_payload, token=token)
                else:
                    group = request(f"/api/group/{group['id']}", group_payload, token=token, method="PUT")

                test_username = "moon_test_" + secrets.token_hex(4)
                test_user = None
                subscription_fetched = False
                test_user_deleted = False
                try:
                    expiry = (datetime.datetime.now(datetime.timezone.utc) +
                        datetime.timedelta(minutes=10)).isoformat()
                    test_user = request("/api/user", {
                        "username": test_username,
                        "status": "active",
                        "expire": expiry,
                        "data_limit": 0,
                        "data_limit_reset_strategy": "no_reset",
                        "proxy_settings": {},
                        "group_ids": [group["id"]],
                        "note": "MoonVPN automatic delivery test"
                    }, token=token)
                    subscription_url = test_user["subscription_url"].rstrip("/") + "/links_base64"
                    req = urllib.request.Request(subscription_url, headers={"User-Agent": "v2rayNG"})
                    with urllib.request.urlopen(req, timeout=30) as response:
                        content = response.read()
                    decoded = base64.b64decode(content + b"===", validate=False)
                    material = decoded + b"\n" + content
                    expected = {
                        "VLESS_REALITY": (b"vless://",), "VLESS_XHTTP": (b"vless://",),
                        "VLESS_GRPC": (b"vless://",), "VMESS_WEBSOCKET": (b"vmess://",),
                        "TROJAN_TLS": (b"trojan://",), "SHADOWSOCKS_2022": (b"ss://",),
                        "HYSTERIA2": (b"hysteria2://", b"hy2://"),
                        "WIREGUARD": (b"wireguard://",)
                    }
                    missing = [name for name, _ in requested
                        if not any(prefix in material for prefix in expected[name])]
                    subscription_fetched = bool(content) and not missing
                    if not subscription_fetched:
                        raise RuntimeError("Test subscription omitted: " + ", ".join(missing))
                    subscription_hash = hashlib.sha256(content).hexdigest()
                finally:
                    if test_user is not None:
                        request("/api/user/" + urllib.parse.quote(test_username), token=token, method="DELETE")
                        test_user_deleted = True

                if not test_user_deleted:
                    raise RuntimeError("The temporary test user could not be deleted")
                state = {
                    "coreId": 1,
                    "inbounds": entries,
                    "hostIds": host_ids,
                    "groupId": group["id"],
                    "subscriptionFetched": subscription_fetched,
                    "endpointReachable": endpoint_reachable,
                    "testUserDeleted": test_user_deleted,
                    "subscriptionSha256": subscription_hash,
                    "testedAt": datetime.datetime.now(datetime.timezone.utc).isoformat()
                }
                os.makedirs("/var/lib/moonvpn", mode=0o700, exist_ok=True)
                with open("/var/lib/moonvpn/pasarguard-provisioning.json", "w", encoding="utf-8") as output:
                    json.dump(state, output)
                os.chmod("/var/lib/moonvpn/pasarguard-provisioning.json", 0o600)
                for entry in entries:
                    print("MOON_INBOUND=" + entry["protocol"] + ":" + str(entry["port"]))
                print("MOON_DELIVERY_EVIDENCE=host,subscription,endpoint,user_deleted")
                PY_PROVISION

                moon_stage="firewall reconciliation"
                python3 - <<'PY_RULES' > /tmp/moon-pg-firewall-rules
                import json
                for item in json.load(open("/var/lib/moonvpn/pasarguard-provisioning.json"))["inbounds"]:
                    for protocol in item["transport"].split(","):
                        print(str(item["port"]) + "|" + protocol)
                PY_RULES
                while IFS='|' read -r inbound_port transport; do
                  if command -v ufw >/dev/null 2>&1 && ufw status | grep -q '^Status: active'; then
                    ufw allow "${'$'}inbound_port/${'$'}transport" comment 'MoonVPN PasarGuard inbound'
                  fi
                  if command -v firewall-cmd >/dev/null 2>&1 && systemctl is-active --quiet firewalld; then
                    firewall-cmd --permanent --add-port="${'$'}inbound_port/${'$'}transport"
                  fi
                done < /tmp/moon-pg-firewall-rules
                rm -f /tmp/moon-pg-firewall-rules
                if command -v firewall-cmd >/dev/null 2>&1 && systemctl is-active --quiet firewalld; then
                  firewall-cmd --reload
                fi
            """.trimIndent(),
            timeoutSeconds = 1_200,
            standardInput = "$domain\n$username\n$password\n${server.host}\n$email\n$inboundSpec\n"
        )
        val provisionedInbounds = parseProvisionedInbounds(result.stdout)
        val hasDeliveryEvidence = result.stdout.lineSequence()
            .any { it.trim() == "MOON_DELIVERY_EVIDENCE=host,subscription,endpoint,user_deleted" }
        val selectionWasFullyProvisioned = provisionedInbounds.toSet() == effectiveInbounds.toSet()
        return PanelOperationResult(
            result.success,
            if (result.success) {
                "PasarGuard, its owner, HTTPS reverse proxy and public URL were configured."
            } else {
                "PasarGuard installation or owner configuration failed."
            },
            failureDetails(result),
            panelUrl = "https://$domain/pasarguard/".takeIf { result.success },
            deliveryEvidence = if (result.success && hasDeliveryEvidence && selectionWasFullyProvisioned) {
                PanelDeliveryEvidence(
                    inbounds = provisionedInbounds,
                    hostConfigured = true,
                    subscriptionFetched = true,
                    endpointReachable = true,
                    testUserDeleted = true
                )
            } else null
        )
    }

    override suspend fun verify(server: ServerConnectionInfo): PanelOperationResult {
        val domain = server.domain.orEmpty().trim().lowercase()
        val owner = server.panelUsername.orEmpty().trim()
        val password = server.panelPassword.orEmpty()
        val result = executor.executeDetailedAsRoot(
            server,
            """
                set -Eeuo pipefail
                moon_stage="verification initialization"
                trap 'moon_code=${'$'}?; printf "MoonVPN verification stage %s failed (exit %s, line %s).\n" \
                  "${'$'}moon_stage" "${'$'}moon_code" "${'$'}LINENO" >&2' ERR
                IFS= read -r domain
                IFS= read -r owner_username
                IFS= read -r owner_password
                export MOON_PG_DOMAIN="${'$'}domain"
                export MOON_PG_OWNER="${'$'}owner_username"
                export MOON_PG_PASSWORD="${'$'}owner_password"
                moon_stage="panel and database readiness"
                test -f /opt/pasarguard/.env
                test -f /var/lib/pasarguard/db.sqlite3
                for attempt in ${'$'}(seq 1 150); do
                  if docker inspect -f '{{.State.Running}}' pasarguard-pasarguard-1 2>/dev/null | \
                    grep -qx true && curl -fsS http://127.0.0.1:8100/ >/dev/null 2>&1; then
                    break
                  fi
                  sleep 2
                done
                docker inspect -f '{{.State.Running}}' pasarguard-pasarguard-1 | grep -qx true
                curl -fsS http://127.0.0.1:8100/ >/dev/null
                moon_stage="certificate and reverse proxy readiness"
                test -s "/var/lib/pasarguard/certs/${'$'}domain.fullchain.pem"
                test -s "/var/lib/pasarguard/certs/${'$'}domain.key"
                nginx -t
                systemctl is-active --quiet nginx
                ss -lnt | grep -Eq ':80[[:space:]]'
                ss -lnt | grep -Eq ':443[[:space:]]'
                public_ready=0
                for attempt in ${'$'}(seq 1 30); do
                  if curl -fsS --max-time 20 --resolve "${'$'}domain:443:127.0.0.1" \
                    "https://${'$'}domain/pasarguard/" >/dev/null 2>&1; then
                    public_ready=1
                    break
                  fi
                  sleep 2
                done
                [ "${'$'}public_ready" -eq 1 ] || {
                  curl -fsS --max-time 20 --resolve "${'$'}domain:443:127.0.0.1" \
                    "https://${'$'}domain/pasarguard/" >/dev/null
                }
                test -s /var/lib/moonvpn/pasarguard-provisioning.json

                # A Node can temporarily lose its Core process after a mobile
                # connection interruption or a delayed config reload. Verify
                # must therefore be self-healing: when a saved listener is
                # missing, re-submit the existing Core config, restart only the
                # affected local Node service, and wait for its listeners.
                moon_stage="saved inbound listener validation"
                if ! python3 - <<'PY_LISTENERS'
                import json, re, sqlite3, subprocess
                state = json.load(open(
                    "/var/lib/moonvpn/pasarguard-provisioning.json", encoding="utf-8"))
                tcp = subprocess.run(["ss", "-lnt"], capture_output=True,
                    text=True, check=False).stdout
                udp = subprocess.run(["ss", "-lnu"], capture_output=True,
                    text=True, check=False).stdout
                def listening(table, port):
                    return re.search(r":" + re.escape(str(port)) + r"(?:\s|${'$'})", table) is not None
                missing = []
                for inbound in state.get("inbounds") or []:
                    transports = inbound.get("transport", "").split(",")
                    if "tcp" in transports and not listening(tcp, inbound["port"]):
                        missing.append(inbound["protocol"] + ":tcp:" + str(inbound["port"]))
                    if "udp" in transports and not listening(udp, inbound["port"]):
                        missing.append(inbound["protocol"] + ":udp:" + str(inbound["port"]))
                db = sqlite3.connect("/var/lib/pasarguard/db.sqlite3")
                for inbound in state.get("inbounds") or []:
                    host = db.execute(
                        "select wireguard_overrides, final_mask_settings from hosts "
                        "where inbound_tag = ?", (inbound["tag"],)).fetchone()
                    if host is None:
                        missing.append(inbound["protocol"] + ":host-settings")
                    elif inbound["protocol"] == "WIREGUARD" and not host[0]:
                        missing.append("WIREGUARD:host-overrides")
                if missing:
                    print("MoonVPN will repair missing listeners: " + ", ".join(missing))
                    raise SystemExit(1)
                PY_LISTENERS
                then
                  # Recover the local process first. Core reload through the
                  # panel API is an additional repair and must not prevent the
                  # service recovery when the owner session is temporarily
                  # unavailable.
                  systemctl restart pg-node-service 2>/dev/null || \
                    (cd /opt/pg-node && docker compose up -d)
                  if python3 - <<'PY_HAS_WG'
                import json
                state = json.load(open("/var/lib/moonvpn/pasarguard-provisioning.json"))
                raise SystemExit(0 if any(
                    item.get("protocol") == "WIREGUARD" for item in state.get("inbounds") or []) else 1)
                PY_HAS_WG
                  then
                    systemctl restart pg-node-wg-service 2>/dev/null || \
                      (cd /opt/pg-node-wg && docker compose up -d)
                  fi

                  if ! python3 - <<'PY_REPAIR'
                import json, os, urllib.parse, urllib.request
                base = "http://127.0.0.1:8100"
                state = json.load(open(
                    "/var/lib/moonvpn/pasarguard-provisioning.json", encoding="utf-8"))
                def request(path, data=None, token=None, method=None):
                    headers = {}
                    body = None
                    if data is not None:
                        body = json.dumps(data).encode()
                        headers["Content-Type"] = "application/json"
                    if token:
                        headers["Authorization"] = "Bearer " + token
                    req = urllib.request.Request(base + path, data=body, headers=headers,
                        method=method or ("POST" if data is not None else "GET"))
                    with urllib.request.urlopen(req, timeout=30) as response:
                        raw = response.read()
                        return json.loads(raw) if raw else {}
                login = urllib.parse.urlencode({
                    "username": os.environ["MOON_PG_OWNER"],
                    "password": os.environ["MOON_PG_PASSWORD"]
                }).encode()
                req = urllib.request.Request(base + "/api/admin/token", data=login,
                    headers={"Content-Type": "application/x-www-form-urlencoded"}, method="POST")
                with urllib.request.urlopen(req, timeout=30) as response:
                    token = json.loads(response.read())["access_token"]

                def restart_core(core):
                    payload = {
                        "name": core.get("name"), "type": core.get("type"),
                        "config": core.get("config") or {},
                        "exclude_inbound_tags": list(core.get("exclude_inbound_tags") or []),
                        "fallbacks_inbound_tags": list(core.get("fallbacks_inbound_tags") or [])
                    }
                    try:
                        request(f"/api/core/{core['id']}?restart_nodes=true", payload,
                            token=token, method="PUT")
                    except Exception as error:
                        # An offline Node can make restart_nodes report a
                        # transient API error. The local service restart below
                        # remains able to fetch the already persisted config.
                        print("Core reload request was deferred until Node recovery: " + str(error))

                inbounds = state.get("inbounds") or []
                xray_core = None
                if any(item.get("protocol") != "WIREGUARD" for item in inbounds):
                    xray_core = request("/api/core/" + str(state.get("coreId", 1)), token=token)
                    config = xray_core.get("config") or {}
                    hysteria_tags = {item["tag"] for item in inbounds
                        if item.get("protocol") == "HYSTERIA2"}
                    for source in config.get("inbounds", []):
                        if source.get("tag") in hysteria_tags:
                            (source.get("streamSettings") or {}).pop("finalmask", None)
                    restart_core(xray_core)
                if any(item.get("protocol") == "WIREGUARD" for item in inbounds):
                    response = request("/api/cores?limit=100", token=token)
                    cores = response.get("cores", response if isinstance(response, list) else [])
                    core = next((item for item in cores if item.get("name") == "Moon WireGuard"), None)
                    if core is None:
                        raise RuntimeError("Moon WireGuard Core is missing")
                    restart_core(core)

                hosts = request("/api/hosts", token=token)
                for index, inbound in enumerate(inbounds):
                    current = next((item for item in hosts
                        if item.get("inbound_tag") == inbound["tag"]), None)
                    if current is None:
                        raise RuntimeError("Host Settings are missing for " + inbound["protocol"])
                    payload = {
                        "remark": current.get("remark") or ("Moon " + inbound["protocol"]),
                        "address": current.get("address") or [os.environ["MOON_PG_DOMAIN"]],
                        "inbound_tag": inbound["tag"], "port": inbound["port"],
                        "sni": current.get("sni") or [], "priority": current.get("priority") or index + 1,
                        "is_disabled": False,
                        "fingerprint": current.get("fingerprint") or ""
                    }
                    if inbound["protocol"] == "WIREGUARD":
                        payload["wireguard_overrides"] = {
                            "allowed_ips": ["0.0.0.0/0"], "mtu": 1280,
                            "keepalive_seconds": 25, "dns": ["1.1.1.1", "8.8.8.8"]
                        }
                    if inbound["protocol"] == "HYSTERIA2":
                        payload["final_mask_settings"] = None
                    request(f"/api/host/{current['id']}", payload, token=token, method="PUT")
                print("MoonVPN re-submitted the saved Core configuration.")
                PY_REPAIR
                  then
                    printf 'Core API reload was unavailable; validating the restarted Node with its saved config.\n' >&2
                  fi

                  moon_stage="Core and Node listener recovery"
                  python3 - <<'PY_WAIT'
                import json, re, subprocess, time
                state = json.load(open(
                    "/var/lib/moonvpn/pasarguard-provisioning.json", encoding="utf-8"))
                def listening(table, port):
                    return re.search(r":" + re.escape(str(port)) + r"(?:\s|${'$'})", table) is not None
                missing = []
                for _ in range(60):
                    tcp = subprocess.run(["ss", "-lnt"], capture_output=True,
                        text=True, check=False).stdout
                    udp = subprocess.run(["ss", "-lnu"], capture_output=True,
                        text=True, check=False).stdout
                    missing = []
                    for inbound in state.get("inbounds") or []:
                        transports = inbound.get("transport", "").split(",")
                        if "tcp" in transports and not listening(tcp, inbound["port"]):
                            missing.append(inbound["protocol"] + " TCP/" + str(inbound["port"]))
                        if "udp" in transports and not listening(udp, inbound["port"]):
                            missing.append(inbound["protocol"] + " UDP/" + str(inbound["port"]))
                    if not missing:
                        print("MoonVPN repaired all selected inbound listeners.")
                        break
                    time.sleep(2)
                if missing:
                    raise RuntimeError("Listeners still unavailable after Core/Node recovery: " +
                        ", ".join(missing))
                PY_WAIT
                fi
                moon_stage="final delivery evidence validation"
                python3 - <<'PY'
                import json, re, sqlite3, subprocess

                state = json.load(open(
                    "/var/lib/moonvpn/pasarguard-provisioning.json", encoding="utf-8"))
                inbounds = state.get("inbounds") or []
                host_ids = state.get("hostIds") or []
                assert inbounds, "No provisioned inbound evidence"
                assert len(host_ids) == len(inbounds), "A selected inbound has no Host"
                assert state.get("subscriptionFetched") is True
                assert state.get("endpointReachable") is True
                assert state.get("testUserDeleted") is True

                tcp = subprocess.run(["ss", "-lnt"], capture_output=True,
                    text=True, check=False).stdout
                udp = subprocess.run(["ss", "-lnu"], capture_output=True,
                    text=True, check=False).stdout

                def listening(table, port):
                    return re.search(r":" + re.escape(str(port)) + r"(?:\s|$)", table) is not None

                for inbound in inbounds:
                    transports = inbound.get("transport", "").split(",")
                    if "tcp" in transports:
                        assert listening(tcp, inbound["port"]), (
                            f"{inbound['protocol']} TCP port {inbound['port']} is not listening")
                    if "udp" in transports:
                        assert listening(udp, inbound["port"]), (
                            f"{inbound['protocol']} UDP port {inbound['port']} is not listening")

                if any(item.get("protocol") == "WIREGUARD" for item in inbounds):
                    assert listening(tcp, 62060), "WireGuard Node service is unavailable"
                    assert listening(tcp, 62061), "WireGuard Node API is unavailable"
                    assert subprocess.run(["sysctl", "-n", "net.ipv4.ip_forward"],
                        capture_output=True, text=True, check=False).stdout.strip() == "1", (
                        "WireGuard IPv4 forwarding is disabled")
                    rules = subprocess.run(["nft", "list", "ruleset"], capture_output=True,
                        text=True, check=False).stdout
                    assert "moon-wg" in rules and "masquerade" in rules, (
                        "WireGuard outbound NAT is missing")

                db = sqlite3.connect("/var/lib/pasarguard/db.sqlite3")
                required = {"admins", "users", "groups", "core_configs", "settings"}
                actual = {r[0] for r in db.execute(
                    "select name from sqlite_master where type='table'")}
                assert required <= actual
                assert db.execute("select count(*) from admins").fetchone()[0] > 0
                for inbound in inbounds:
                    host = db.execute(
                        "select wireguard_overrides, final_mask_settings from hosts "
                        "where inbound_tag = ?", (inbound["tag"],)).fetchone()
                    assert host is not None, "Host Settings are missing for " + inbound["protocol"]
                    if inbound["protocol"] == "WIREGUARD":
                        overrides = json.loads(host[0]) if isinstance(host[0], str) else host[0]
                        assert overrides and overrides.get("allowed_ips"), (
                            "WireGuard Host overrides are missing")
                        assert overrides.get("keepalive_seconds") == 25
                        assert overrides.get("dns"), "WireGuard DNS is missing"
                for inbound in inbounds:
                    print("MOON_INBOUND=" + inbound["protocol"] + ":" + str(inbound["port"]))
                print("MOON_DELIVERY_EVIDENCE=host,subscription,endpoint,user_deleted")
                PY
            """.trimIndent(),
            timeoutSeconds = 600,
            standardInput = "$domain\n$owner\n$password\n"
        )
        val inbounds = parseProvisionedInbounds(result.stdout)
        val hasEvidence = result.stdout.lineSequence().any {
            it.trim() == "MOON_DELIVERY_EVIDENCE=host,subscription,endpoint,user_deleted"
        }
        return PanelOperationResult(
            result.success,
            if (result.success) "PasarGuard panel, database, owner and public HTTPS proxy were verified."
            else "PasarGuard verification failed.",
            failureDetails(result),
            panelUrl = server.domain?.let { "https://${it.trim().lowercase()}/pasarguard/" }
                .takeIf { result.success },
            deliveryEvidence = if (result.success && hasEvidence && inbounds.isNotEmpty()) {
                PanelDeliveryEvidence(
                    inbounds = inbounds,
                    hostConfigured = true,
                    subscriptionFetched = true,
                    endpointReachable = true,
                    testUserDeleted = true
                )
            } else null
        )
    }

    internal fun parseProvisionedInbounds(output: String): List<InboundChoice> =
        output.lineSequence()
            .map(String::trim)
            .filter { it.startsWith("MOON_INBOUND=") }
            .mapNotNull { line ->
                val parts = line.substringAfter('=').split(':', limit = 2)
                val protocol = parts.firstOrNull()?.let {
                    runCatching { TunnelProtocol.valueOf(it) }.getOrNull()
                }
                val port = parts.getOrNull(1)?.toIntOrNull()
                if (protocol != null && port != null) InboundChoice(protocol, port) else null
            }
            .distinct()
            .toList()

    private fun failureDetails(result: SshCommandResult): String =
        listOfNotNull(
            result.stderr.ifBlank { null },
            result.error?.takeIf(String::isNotBlank)
        ).distinct().joinToString("\n")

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

    private fun validEmail(value: String): Boolean =
        value.length in 5..254 &&
            value.matches(Regex("^[A-Za-z0-9.!#${'$'}%&'*+/=?^_`{|}~-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,63}${'$'}"))
}
