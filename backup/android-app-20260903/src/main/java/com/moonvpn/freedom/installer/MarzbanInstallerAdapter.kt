package com.moonvpn.freedom.installer

import android.util.Base64
import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.provisioning.InboundChoice
import com.moonvpn.freedom.provisioning.MarzbanPostInstallPlanFactory
import com.moonvpn.freedom.provisioning.PanelCapabilityMatrix
import com.moonvpn.freedom.provisioning.TunnelProtocol
import java.nio.charset.StandardCharsets

class MarzbanInstallerAdapter(
    private val executor: SshCommandExecutor = SshCommandExecutor()
) : PanelInstallerAdapter {

    override val panel: PanelType = PanelType.MARZBAN

    override suspend fun createBackup(
        server: ServerConnectionInfo
    ): PanelBackup {
        val result = executor.executeDetailedAsRoot(
            server = server,
            command = """
                set -eu
                backup_dir=/var/backups/moonvpn
                mkdir -p "${'$'}backup_dir"
                stamp=${'$'}(date -u +%Y%m%dT%H%M%SZ)
                archive="${'$'}backup_dir/marzban-${'$'}stamp.tar.gz"
                staging=""
                cleanup_staging() {
                  if [ -n "${'$'}staging" ]; then rm -rf -- "${'$'}staging"; fi
                }
                trap cleanup_staging EXIT
                paths=""
                if [ -d /opt/marzban ]; then
                  paths="${'$'}paths opt/marzban"
                fi
                if [ -d /var/lib/marzban ]; then
                  paths="${'$'}paths var/lib/marzban"
                fi
                if [ -z "${'$'}paths" ]; then
                  echo NONE
                else
                  # A live SQLite file may have committed pages in WAL. Add a
                  # standalone backup-API snapshot specifically for migration;
                  # keep the full directory archive for ordinary rollback.
                  if [ -s /var/lib/marzban/db.sqlite3 ]; then
                    staging=${'$'}(mktemp -d)
                    install -d -m 700 "${'$'}staging/var/lib/marzban"
                    python3 - <<PY_SQLITE_BACKUP
                import sqlite3
                source = sqlite3.connect("file:/var/lib/marzban/db.sqlite3?mode=ro", uri=True)
                destination = sqlite3.connect("${'$'}staging/var/lib/marzban/moongate-migration.sqlite3")
                source.backup(destination)
                assert destination.execute("pragma integrity_check").fetchone()[0] == "ok"
                destination.close()
                source.close()
                PY_SQLITE_BACKUP
                    tar -czf "${'$'}archive" -C / ${'$'}paths \
                      -C "${'$'}staging" var/lib/marzban/moongate-migration.sqlite3
                  else
                    tar -C / -czf "${'$'}archive" ${'$'}paths
                  fi
                  chmod 600 "${'$'}archive"
                  echo "${'$'}archive"
                fi
            """.trimIndent(),
            timeoutSeconds = 120
        )

        check(result.success) {
            listOfNotNull(result.error, result.stderr.ifBlank { null }, result.stdout.ifBlank { null })
                .joinToString("\n")
                .ifBlank { "Could not create the Marzban backup." }
        }

        val archive = result.stdout.lineSequence()
            .map(String::trim)
            .lastOrNull { it == "NONE" || it.startsWith("/var/backups/moonvpn/") }

        return PanelBackup(
            remoteArchive = archive?.takeUnless { it == "NONE" }
        )
    }

    override suspend fun install(
        server: ServerConnectionInfo
    ): PanelOperationResult {
        val result = executor.executeDetailedAsRoot(
            server = server,
            command = """
                set -eu
                log=/var/log/moonvpn-marzban-install.log
                panel_ready() {
                  command -v marzban >/dev/null 2>&1 &&
                  test -f /opt/marzban/.env &&
                  docker inspect -f '{{.State.Running}}' marzban-marzban-1 \
                    2>/dev/null | grep -qx true
                }
                api_ready() {
                  curl -fsS --max-time 5 \
                    http://127.0.0.1:8000/openapi.json >/dev/null 2>&1
                }
                fail_if_oom() {
                  docker inspect marzban-marzban-1 >/dev/null 2>&1 || return 0
                  oom=${'$'}(docker inspect -f '{{.State.OOMKilled}}' marzban-marzban-1 2>/dev/null || echo false)
                  code=${'$'}(docker inspect -f '{{.State.ExitCode}}' marzban-marzban-1 2>/dev/null || echo 0)
                  if [ "${'$'}oom" = true ] || [ "${'$'}code" = 137 ]; then
                    echo 'Marzban was stopped by the kernel with exit code 137 because RAM/Swap is insufficient. Return to preflight, approve the recommended Swap, then continue from this step.' >&2
                    free -h >&2 || true
                    exit 137
                  fi
                }
                remove_stopped_conflict() {
                  container_id=${'$'}(docker ps -aq --filter name='^/marzban-marzban-1$' | head -n 1 || true)
                  [ -n "${'$'}container_id" ] || return 0
                  running=${'$'}(docker inspect -f '{{.State.Running}}' "${'$'}container_id" 2>/dev/null || echo false)
                  if [ "${'$'}running" != true ]; then
                    docker rm -f "${'$'}container_id" >/dev/null 2>&1 || true
                  fi
                }
                stabilize_panel() {
                  fail_if_oom
                  remove_stopped_conflict
                  if [ -f /opt/marzban/docker-compose.yml ]; then
                    (cd /opt/marzban && timeout 120s docker compose up -d --remove-orphans) >/dev/null 2>&1 || true
                  elif command -v marzban >/dev/null 2>&1; then
                    timeout 120s marzban up -n >/dev/null 2>&1 || true
                  fi
                  for stable_attempt in ${'$'}(seq 1 90); do
                    fail_if_oom
                    if panel_ready && api_ready; then
                      return 0
                    fi
                    sleep 3
                  done
                  docker ps -a >&2 || true
                  docker logs --tail 120 marzban-marzban-1 >&2 || true
                  return 1
                }
                if panel_ready && api_ready; then
                  exit 0
                fi
                if panel_ready; then
                  stabilize_panel && exit 0
                fi
                nohup bash -c "${'$'}(curl -fsSL https://github.com/Gozargah/Marzban-scripts/raw/master/marzban.sh)" @ install >"${'$'}log" 2>&1 </dev/null &
                installer_pid=${'$'}!
                installer_done=0
                installer_status=0
                for attempt in ${'$'}(seq 1 300); do
                  fail_if_oom
                  if [ "${'$'}installer_done" -eq 0 ] &&
                     ! kill -0 "${'$'}installer_pid" 2>/dev/null; then
                    installer_done=1
                    wait "${'$'}installer_pid" || installer_status=${'$'}?
                    if [ "${'$'}installer_status" -ne 0 ]; then
                      # The upstream installer can exit non-zero even after
                      # Docker has successfully started a healthy Marzban.
                      # Prefer real container and local API health over that
                      # process status before reporting a failed install.
                      if stabilize_panel; then
                        exit 0
                      fi
                      tail -n 80 "${'$'}log" >&2 || true
                      exit "${'$'}installer_status"
                    fi
                  fi
                  # Do not terminate the upstream installer merely because the
                  # API answers. Let it finish its own final steps naturally,
                  # then accept the installation only while health stays good.
                  if [ "${'$'}installer_done" -eq 1 ] && panel_ready && api_ready; then
                    exit 0
                  fi
                  sleep 5
                done
                tail -n 80 "${'$'}log" >&2 || true
                echo "Marzban installation timed out while waiting for the panel API; continue from the saved step." >&2
                exit 1
            """.trimIndent(),
            timeoutSeconds = 1_560
        )

        if (!result.success) {
            return PanelOperationResult(
                success = false,
                message = "Marzban installation failed.",
                details = result.error ?: result.stderr
            )
        }

        val panelUsername = server.panelUsername
            ?.trim()
            ?.takeIf(String::isNotBlank)
            ?.let(MarzbanPostInstallPlanFactory::normalizeAdminUsername)
        val panelPassword = server.panelPassword
        if (!panelUsername.isNullOrBlank() &&
            !MarzbanPostInstallPlanFactory.validAdminUsername(panelUsername)
        ) {
            return PanelOperationResult(
                success = false,
                message = "Marzban administrator username is invalid.",
                details = "Use the exact username you want to receive in the panel. It must contain 3-32 letters, numbers, or underscores; MoonVPN will not rename it automatically."
            )
        }
        val adminResult =
            if (!panelUsername.isNullOrBlank() && !panelPassword.isNullOrBlank()) {
                executor.executeDetailedAsRoot(
                    server = server,
                    command = """
                        set -eu
                        exec 9>/var/lock/moonvpn-marzban-operation.lock
                        # A previous mobile SSH request can keep completing after Android loses its channel.
                        # Wait for that resumable server task instead of reporting a false conflict.
                        flock -w 180 9 || {
                          echo 'Another MoonVPN Marzban task is still running. Wait a little, then continue from the saved step.' >&2
                          exit 75
                        }
                        IFS= read -r panel_username
                        IFS= read -r MARZBAN_ADMIN_PASSWORD
                        IFS= read -r telegram_admin_id
                        export MARZBAN_ADMIN_PASSWORD
                        api_ready() {
                          curl -fsS --max-time 5 \
                            http://127.0.0.1:8000/openapi.json >/dev/null 2>&1
                        }
                        fail_if_oom() {
                          docker inspect marzban-marzban-1 >/dev/null 2>&1 || return 0
                          oom=${'$'}(docker inspect -f '{{.State.OOMKilled}}' marzban-marzban-1 2>/dev/null || echo false)
                          code=${'$'}(docker inspect -f '{{.State.ExitCode}}' marzban-marzban-1 2>/dev/null || echo 0)
                          if [ "${'$'}oom" = true ] || [ "${'$'}code" = 137 ]; then
                            echo 'Marzban stopped with exit code 137 because RAM/Swap is insufficient. Approve Swap in preflight, then resume.' >&2
                            free -h >&2 || true
                            exit 137
                          fi
                        }
                        remove_stopped_conflict() {
                          container_id=${'$'}(docker ps -aq --filter name='^/marzban-marzban-1$' | head -n 1 || true)
                          [ -n "${'$'}container_id" ] || return 0
                          running=${'$'}(docker inspect -f '{{.State.Running}}' "${'$'}container_id" 2>/dev/null || echo false)
                          if [ "${'$'}running" != true ]; then
                            docker rm -f "${'$'}container_id" >/dev/null 2>&1 || true
                          fi
                        }
                        running_container_id() {
                          docker ps -q --filter name='^/marzban-marzban-1$' | head -n 1
                        }
                        token_ok() {
                          curl -fsS --max-time 10 \
                            --data-urlencode "username=${'$'}panel_username" \
                            --data-urlencode "password=${'$'}MARZBAN_ADMIN_PASSWORD" \
                            http://127.0.0.1:8000/api/admin/token 2>/dev/null | \
                            grep -q '"access_token"'
                        }
                        recover_api_once() {
                          fail_if_oom
                          if [ -n "${'$'}(running_container_id)" ]; then
                            # A running container may still need a few seconds
                            # for migrations/startup. Do not restart it while
                            # the API wait loop is already handling that state.
                            return 0
                          fi
                          remove_stopped_conflict
                          if [ -f /opt/marzban/docker-compose.yml ]; then
                            (cd /opt/marzban && timeout 60s docker compose up -d --remove-orphans) \
                              >/dev/null 2>&1 || true
                          elif command -v marzban >/dev/null 2>&1; then
                            timeout 60s marzban up -n >/dev/null 2>&1 || true
                          fi
                        }
                        if ! api_ready; then
                          recover_api_once
                        fi
                        for attempt in ${'$'}(seq 1 45); do
                          fail_if_oom
                          api_ready && break
                          if [ "${'$'}attempt" -eq 45 ]; then
                            echo "Marzban API did not become ready for administrator creation." >&2
                            docker logs --tail 80 marzban-marzban-1 >&2 || true
                            exit 64
                          fi
                          sleep 2
                        done
                        token_ok && exit 0
                        set -- admin create \
                          --username "${'$'}panel_username" \
                          --sudo \
                          --discord-webhook ""
                        if [ -n "${'$'}telegram_admin_id" ]; then
                          set -- "${'$'}@" --telegram-id "${'$'}telegram_admin_id"
                        fi
                        set +e
                        container_id=${'$'}(running_container_id)
                        if [ -z "${'$'}container_id" ]; then
                          echo "Marzban container is not running for administrator creation." >&2
                          exit 66
                        fi
                        create_output=${'$'}(
                          timeout --signal=TERM 60s \
                            docker exec -e MARZBAN_ADMIN_PASSWORD \
                            "${'$'}container_id" marzban-cli "${'$'}@" </dev/null 2>&1
                        )
                        status=${'$'}?
                        set -e
                        if [ "${'$'}status" -ne 0 ]; then
                          if [ "${'$'}status" -eq 124 ]; then
                            echo "Marzban administrator command exceeded its 60-second limit." >&2
                          fi
                          printf '%s\n' "${'$'}create_output" >&2
                          exit "${'$'}status"
                        fi
                        for attempt in ${'$'}(seq 1 20); do
                          token_ok && exit 0
                          sleep 2
                        done
                        echo "Marzban administrator was created, but token verification did not pass." >&2
                        printf '%s\n' "${'$'}create_output" >&2
                        exit 65
                    """.trimIndent(),
                    standardInput = "$panelUsername\n$panelPassword\n${server.marzbanTelegramChatId.orEmpty().trim()}\n",
                    timeoutSeconds = 420
                )
            } else {
                null
            }

        val telegramChatId = server.marzbanTelegramChatId.orEmpty().trim()
        val telegramBotToken = server.marzbanTelegramBotToken.orEmpty().trim()
        val backupResult = if (
            adminResult?.success != false &&
            telegramChatId.isNotBlank() &&
            telegramBotToken.isNotBlank()
        ) {
            executor.executeDetailedAsRoot(
                server = server,
                command = """
                    set -euo pipefail
                    exec 9>/var/lock/moonvpn-marzban-operation.lock
                    flock -w 20 9 || {
                      echo 'Another MoonVPN Marzban task is still running. Wait a little, then continue from the saved step.' >&2
                      exit 75
                    }
                    IFS= read -r backup_chat_id
                    IFS= read -r backup_bot_token
                    case "${'$'}backup_chat_id" in
                      -[0-9]*|[0-9]*) ;;
                      *) echo 'Telegram Chat ID must be numeric.' >&2; exit 71;;
                    esac
                    case "${'$'}backup_bot_token" in
                      [0-9]*:*) ;;
                      *) echo 'Telegram Bot Token format is invalid.' >&2; exit 72;;
                    esac
                    env_file=/opt/marzban/.env
                    test -f "${'$'}env_file"
                    install -d -m 700 /var/backups/moonvpn/marzban
                    cp -a "${'$'}env_file" /var/backups/moonvpn/marzban/env-before-telegram
                    chmod 600 /var/backups/moonvpn/marzban/env-before-telegram
                    sed -i \
                      '/^TELEGRAM_API_TOKEN=/d;
                       /^TELEGRAM_ADMIN_ID=/d;
                       /^BACKUP_SERVICE_ENABLED=/d;
                       /^BACKUP_TELEGRAM_BOT_KEY=/d;
                       /^BACKUP_TELEGRAM_CHAT_ID=/d;
                       /^BACKUP_CRON_SCHEDULE=/d' "${'$'}env_file"
                    {
                      printf 'TELEGRAM_API_TOKEN=%s\n' "${'$'}backup_bot_token"
                      printf 'TELEGRAM_ADMIN_ID=%s\n' "${'$'}backup_chat_id"
                      printf 'BACKUP_SERVICE_ENABLED=true\n'
                      printf 'BACKUP_TELEGRAM_BOT_KEY=%s\n' "${'$'}backup_bot_token"
                      printf 'BACKUP_TELEGRAM_CHAT_ID=%s\n' "${'$'}backup_chat_id"
                      printf 'BACKUP_CRON_SCHEDULE="0 0 * * *"\n'
                    } >> "${'$'}env_file"
                    chmod 600 "${'$'}env_file"
                    command -v crontab >/dev/null 2>&1 || {
                      export DEBIAN_FRONTEND=noninteractive
                      apt-get update -y >/dev/null
                      apt-get install -y cron >/dev/null
                    }
                    marzban_command=${'$'}(command -v marzban)
                    temporary_cron=${'$'}(mktemp)
                    trap 'rm -f "${'$'}temporary_cron"' EXIT
                    crontab -l 2>/dev/null | grep -v '# marzban-backup-service' > "${'$'}temporary_cron" || true
                    printf '0 0 * * * /usr/bin/bash -c '\''%s backup'\'' # marzban-backup-service\n' \
                      "${'$'}marzban_command" >> "${'$'}temporary_cron"
                    crontab "${'$'}temporary_cron"
                    systemctl enable --now cron >/dev/null 2>&1 || true
                    if docker ps -q --filter name='^/marzban-marzban-1$' | grep -q .; then
                      timeout 90s docker restart marzban-marzban-1 >/dev/null
                    elif [ -f /opt/marzban/docker-compose.yml ]; then
                      (cd /opt/marzban && timeout 90s docker compose up -d --remove-orphans) >/dev/null
                    else
                      timeout 90s marzban up -n >/dev/null
                    fi
                    grep -Fxq 'BACKUP_SERVICE_ENABLED=true' "${'$'}env_file"
                    grep -Fq 'BACKUP_CRON_SCHEDULE="0 0 * * *"' "${'$'}env_file"
                    crontab -l | grep -Fq '# marzban-backup-service'
                    echo 'Marzban official Telegram backup service was configured for every 24 hours.'
                """.trimIndent(),
                standardInput = "$telegramChatId\n$telegramBotToken\n",
                timeoutSeconds = 600
            )
        } else {
            null
        }

        val adminSucceeded = adminResult?.success ?: true
        val backupSucceeded = backupResult?.success ?: true
        return PanelOperationResult(
            success = adminSucceeded && backupSucceeded,
            message =
                if (adminResult == null) {
                    "Official Marzban installer completed; panel credentials were not provided."
                } else if (!adminResult.success) {
                    "Marzban was installed, but panel administrator creation failed."
                } else if (backupResult?.success == false) {
                    "Marzban administrator was created, but automatic Telegram backup configuration failed."
                } else if (backupResult?.success == true) {
                    "Official Marzban installer, administrator and 24-hour Telegram backup were configured."
                } else {
                    "Official Marzban installer completed and the panel administrator was created."
                },
            details = listOfNotNull(
                adminResult?.takeUnless { it.success }?.let { it.error ?: it.stderr },
                backupResult?.takeUnless { it.success }?.let { it.error ?: it.stderr }
            ).filter(String::isNotBlank).joinToString("\n")
        )
    }

    override suspend fun install(
        server: ServerConnectionInfo,
        requestedInbounds: List<InboundChoice>
    ): PanelOperationResult {
        if (requestedInbounds.isEmpty()) {
            return PanelOperationResult(
                success = false,
                message = "Select at least one Marzban inbound before installation."
            )
        }
        val supported = PanelCapabilityMatrix.forPanel(PanelType.MARZBAN).protocols
        // This protocol is reserved for the free Marzban path for now; it is
        // intentionally not added to the general Plus selector yet.
        val unsupported = requestedInbounds.map { it.protocol }
            .filterNot { it in supported || it == TunnelProtocol.VLESS_WEBSOCKET }
        if (unsupported.isNotEmpty()) {
            return PanelOperationResult(
                success = false,
                message = "Marzban does not support the selected inbound: " +
                    unsupported.joinToString { it.title }
            )
        }
        if (requestedInbounds.map { it.port }.distinct().size != requestedInbounds.size ||
            requestedInbounds.any { it.port !in 1024..65535 }
        ) {
            return PanelOperationResult(
                success = false,
                message = "Every Marzban inbound must use a unique valid port."
            )
        }

        val installation = install(server)
        if (!installation.success) return installation

        // Public HTTPS is needed before TLS inbounds and their Host Settings
        // can be generated and tested.
        val publicAccess = verify(server)
        if (!publicAccess.success) return publicAccess

        val panelUsername = server.panelUsername.orEmpty()
            .let(MarzbanPostInstallPlanFactory::normalizeAdminUsername)
        val panelPassword = server.panelPassword.orEmpty()
        val domain = server.domain.orEmpty().trim().lowercase()
        if (panelUsername.isBlank() || panelPassword.isBlank()) {
            return PanelOperationResult(false, "Marzban Plus requires panel administrator credentials.")
        }
        if (!MarzbanPostInstallPlanFactory.validAdminUsername(panelUsername)) {
            return PanelOperationResult(
                false,
                "Marzban administrator username is invalid.",
                "Use the exact username you want to receive in the panel. It must contain 3-32 letters, numbers, or underscores; MoonVPN will not rename it automatically."
            )
        }
        val inboundSpec = requestedInbounds.joinToString("\n") {
            "${it.protocol.name}|${it.port}"
        }
        val inboundSpec64 = Base64.encodeToString(
            inboundSpec.toByteArray(StandardCharsets.UTF_8),
            Base64.NO_WRAP
        )
        val provision = executor.executeDetailedAsRoot(
            server = server,
            command = """
                set -eu
                IFS= read -r public_domain
                IFS= read -r panel_username
                IFS= read -r panel_password
                IFS= read -r inbound_spec64
                export MOON_DOMAIN="${'$'}public_domain"
                export MOON_PANEL_USERNAME="${'$'}panel_username"
                export MOON_PANEL_PASSWORD="${'$'}panel_password"
                export MOON_INBOUND_SPEC64="${'$'}inbound_spec64"
                python3 - <<'PY_MARZBAN'
                import base64, datetime, hashlib, json, os, secrets, socket
                import subprocess, time, urllib.error, urllib.parse, urllib.request

                base = "http://127.0.0.1:8000"
                domain = os.environ["MOON_DOMAIN"]
                owner = os.environ["MOON_PANEL_USERNAME"]
                password = os.environ["MOON_PANEL_PASSWORD"]
                requested = []
                for line in base64.b64decode(os.environ["MOON_INBOUND_SPEC64"]).decode().splitlines():
                    protocol, port = line.split("|", 1)
                    requested.append((protocol, int(port)))

                tags = {
                    "VLESS_REALITY": "MOON_VLESS_REALITY",
                    "VLESS_WEBSOCKET": "MOON_VLESS_WEBSOCKET",
                    "VLESS_XHTTP": "MOON_VLESS_XHTTP",
                    "VLESS_GRPC": "MOON_VLESS_GRPC",
                    "VMESS_WEBSOCKET": "MOON_VMESS_WEBSOCKET",
                    "TROJAN_TLS": "MOON_TROJAN_TLS",
                    "SHADOWSOCKS_2022": "MOON_SHADOWSOCKS_2022",
                }

                def request(path, payload=None, token=None, method=None, timeout=45):
                    data = None if payload is None else json.dumps(payload).encode()
                    headers = {"Accept": "application/json"}
                    if data is not None:
                        headers["Content-Type"] = "application/json"
                    if token:
                        headers["Authorization"] = "Bearer " + token
                    req = urllib.request.Request(base + path, data=data, headers=headers,
                        method=method or ("POST" if data is not None else "GET"))
                    with urllib.request.urlopen(req, timeout=timeout) as response:
                        body = response.read()
                    return json.loads(body) if body else None

                login = urllib.parse.urlencode({"username": owner, "password": password}).encode()
                req = urllib.request.Request(base + "/api/admin/token", data=login,
                    headers={"Content-Type": "application/x-www-form-urlencoded"})
                with urllib.request.urlopen(req, timeout=30) as response:
                    token = json.load(response)["access_token"]

                cert = "/var/lib/marzban/certs/" + domain + ".cer"
                key = cert + ".key"
                if not os.path.isfile(cert) or not os.path.isfile(key):
                    raise RuntimeError("Marzban TLS certificate files are missing")

                def x25519():
                    output = subprocess.check_output(
                        ["docker", "exec", "marzban-marzban-1", "xray", "x25519"],
                        text=True, timeout=20)
                    values = {}
                    for line in output.splitlines():
                        if ":" in line:
                            name, value = line.split(":", 1)
                            values[name.strip().lower()] = value.strip()
                    return values["private key"], values["public key"]

                def reality(old):
                    current = (((old or {}).get("streamSettings") or {})
                        .get("realitySettings") or {})
                    private = current.get("privateKey")
                    public = current.get("publicKey")
                    if not private or not public:
                        private, public = x25519()
                    return {
                        "show": False,
                        "dest": "www.cloudflare.com:443",
                        "xver": 0,
                        "serverNames": ["www.cloudflare.com", "cloudflare.com"],
                        "privateKey": private,
                        "publicKey": public,
                        "shortIds": current.get("shortIds") or [secrets.token_hex(8)],
                    }

                def tls():
                    return {"serverName": domain, "alpn": ["h2", "http/1.1"],
                        "certificates": [{"certificateFile": cert, "keyFile": key}]}

                sniffing = {"enabled": True, "destOverride": ["http", "tls", "quic"]}
                def inbound(name, port, old=None):
                    tag = tags[name]
                    if name == "VLESS_REALITY":
                        return {"tag": tag, "listen": "0.0.0.0", "port": port,
                            "protocol": "vless", "settings": {"clients": [], "decryption": "none"},
                            "streamSettings": {"network": "tcp", "security": "reality",
                                "tcpSettings": {}, "realitySettings": reality(old)},
                            "sniffing": sniffing}
                    if name == "VLESS_WEBSOCKET":
                        return {"tag": tag, "listen": "0.0.0.0", "port": port,
                            "protocol": "vless", "settings": {"clients": [], "decryption": "none"},
                            "streamSettings": {"network": "ws", "security": "tls",
                                "wsSettings": {"path": "/moon-ws", "headers": {}}, "tlsSettings": tls()},
                            "sniffing": sniffing}
                    if name == "VLESS_XHTTP":
                        return {"tag": tag, "listen": "0.0.0.0", "port": port,
                            "protocol": "vless", "settings": {"clients": [], "decryption": "none"},
                            "streamSettings": {"network": "xhttp", "security": "tls",
                                "xhttpSettings": {"path": "/moon-xhttp"}, "tlsSettings": tls()},
                            "sniffing": sniffing}
                    if name == "VLESS_GRPC":
                        return {"tag": tag, "listen": "0.0.0.0", "port": port,
                            "protocol": "vless", "settings": {"clients": [], "decryption": "none"},
                            "streamSettings": {"network": "grpc", "security": "tls",
                                "grpcSettings": {"serviceName": "moon-grpc"}, "tlsSettings": tls()},
                            "sniffing": sniffing}
                    if name == "VMESS_WEBSOCKET":
                        return {"tag": tag, "listen": "0.0.0.0", "port": port,
                            "protocol": "vmess", "settings": {"clients": []},
                            "streamSettings": {"network": "ws", "security": "tls",
                                "wsSettings": {"path": "/moon-ws"}, "tlsSettings": tls()},
                            "sniffing": sniffing}
                    if name == "TROJAN_TLS":
                        return {"tag": tag, "listen": "0.0.0.0", "port": port,
                            "protocol": "trojan", "settings": {"clients": []},
                            "streamSettings": {"network": "tcp", "security": "tls",
                                "tcpSettings": {}, "tlsSettings": tls()}, "sniffing": sniffing}
                    if name == "SHADOWSOCKS_2022":
                        old_password = ((old or {}).get("settings") or {}).get("password")
                        return {"tag": tag, "listen": "0.0.0.0", "port": port,
                            "protocol": "shadowsocks", "settings": {
                                "method": "2022-blake3-aes-128-gcm",
                                "password": old_password or base64.b64encode(os.urandom(16)).decode(),
                                "network": "tcp,udp", "clients": []}}
                    raise RuntimeError("Unsupported Marzban inbound " + name)

                config = request("/api/core/config", token=token)
                old_by_tag = {item.get("tag"): item for item in config.get("inbounds", [])}
                managed = set(tags.values())
                retained = [item for item in config.get("inbounds", [])
                    if item.get("tag") not in managed]
                generated = [inbound(name, port, old_by_tag.get(tags[name]))
                    for name, port in requested]
                config["inbounds"] = retained + generated
                config.setdefault("outbounds", [
                    {"protocol": "freedom", "tag": "DIRECT"},
                    {"protocol": "blackhole", "tag": "BLOCK"},
                ])
                config.setdefault("routing", {"rules": [
                    {"type": "field", "ip": ["geoip:private"], "outboundTag": "BLOCK"},
                    {"type": "field", "protocol": ["bittorrent"], "outboundTag": "BLOCK"},
                ]})
                request("/api/core/config", config, token, method="PUT", timeout=90)
                request("/api/core/restart", token=token, method="POST", timeout=90)

                entries = []
                for name, port in requested:
                    transport = "tcp,udp" if name == "SHADOWSOCKS_2022" else "tcp"
                    entries.append({"protocol": name, "tag": tags[name], "port": port,
                        "transport": transport})

                active = False
                for _ in range(60):
                    tcp = subprocess.run(["ss", "-lnt"], capture_output=True,
                        text=True, check=False).stdout
                    udp = subprocess.run(["ss", "-lnu"], capture_output=True,
                        text=True, check=False).stdout
                    active = all((f":{item['port']} " in tcp) and
                        ("udp" not in item["transport"] or f":{item['port']} " in udp)
                        for item in entries)
                    if active:
                        break
                    time.sleep(2)
                if not active:
                    raise RuntimeError("One or more selected Marzban inbound ports did not listen")

                hosts = request("/api/hosts", token=token)
                for item in entries:
                    name, tag, port = item["protocol"], item["tag"], item["port"]
                    is_tls = name in ("VLESS_WEBSOCKET", "VLESS_XHTTP", "VLESS_GRPC", "VMESS_WEBSOCKET", "TROJAN_TLS")
                    is_reality = name == "VLESS_REALITY"
                    path = "/moon-xhttp" if name == "VLESS_XHTTP" else (
                        "/moon-ws" if name in ("VLESS_WEBSOCKET", "VMESS_WEBSOCKET") else None)
                    hosts[tag] = [{
                        "remark": "Moon " + name.replace("_", " ").title(),
                        "address": domain,
                        "port": port,
                        "sni": "www.cloudflare.com" if is_reality else (domain if is_tls else None),
                        "host": domain if name in ("VLESS_WEBSOCKET", "VLESS_XHTTP", "VMESS_WEBSOCKET") else None,
                        "path": path,
                        "security": "tls" if is_tls else "inbound_default",
                        "alpn": "h2,http/1.1" if is_tls else "",
                        "fingerprint": "chrome" if is_tls or is_reality else "",
                        "allowinsecure": False,
                        "is_disabled": False,
                    }]
                request("/api/hosts", hosts, token, method="PUT", timeout=60)
                saved_hosts = request("/api/hosts", token=token)
                for item in entries:
                    name, tag = item["protocol"], item["tag"]
                    host_rows = saved_hosts.get(tag) or []
                    first = host_rows[0] if host_rows else {}
                    if name == "VLESS_REALITY" and first.get("sni") not in (
                        "www.cloudflare.com", "cloudflare.com"
                    ):
                        raise RuntimeError(
                            "Marzban Reality Host Setting SNI was not saved correctly"
                        )
                    if name == "VLESS_XHTTP" and (
                        first.get("security") != "tls" or
                        first.get("sni") != domain or
                        first.get("path") != "/moon-xhttp"
                    ):
                        raise RuntimeError(
                            "Marzban XHTTP Host Setting was not saved correctly"
                        )
                    if name == "VLESS_WEBSOCKET" and (
                        first.get("security") != "tls" or
                        first.get("sni") != domain or
                        first.get("path") != "/moon-ws"
                    ):
                        raise RuntimeError(
                            "Marzban VLESS WebSocket Host Setting was not saved correctly"
                        )

                protocols = {}
                for item in entries:
                    api_protocol = {
                        "VLESS_REALITY": "vless", "VLESS_WEBSOCKET": "vless", "VLESS_XHTTP": "vless",
                        "VLESS_GRPC": "vless", "VMESS_WEBSOCKET": "vmess",
                        "TROJAN_TLS": "trojan", "SHADOWSOCKS_2022": "shadowsocks",
                    }[item["protocol"]]
                    protocols.setdefault(api_protocol, []).append(item["tag"])
                test_username = "moon_test_" + secrets.token_hex(4)
                test_user = None
                subscription_fetched = False
                deleted = False
                try:
                    test_user = request("/api/user", {
                        "username": test_username,
                        "status": "active",
                        "expire": int(time.time()) + 600,
                        "data_limit": 0,
                        "data_limit_reset_strategy": "no_reset",
                        "proxies": {name: {} for name in protocols},
                        "inbounds": protocols,
                        "note": "MoonVPN automatic Plus delivery test",
                    }, token=token)
                    subscription_url = test_user["subscription_url"]
                    if subscription_url.startswith("/"):
                        subscription_url = "https://" + domain + subscription_url
                    req = urllib.request.Request(subscription_url,
                        headers={"User-Agent": "v2rayNG"})
                    with urllib.request.urlopen(req, timeout=30) as response:
                        content = response.read()
                    try:
                        decoded = base64.b64decode(content + b"===", validate=False)
                    except Exception:
                        decoded = b""
                    material = content + b"\n" + decoded
                    expected = {
                        "VLESS_REALITY": b"vless://", "VLESS_WEBSOCKET": b"vless://", "VLESS_XHTTP": b"vless://",
                        "VLESS_GRPC": b"vless://", "VMESS_WEBSOCKET": b"vmess://",
                        "TROJAN_TLS": b"trojan://", "SHADOWSOCKS_2022": b"ss://",
                    }
                    missing = [item["protocol"] for item in entries
                        if expected[item["protocol"]] not in material]
                    if missing:
                        raise RuntimeError("Test subscription omitted: " + ", ".join(missing))
                    subscription_fetched = bool(content)
                finally:
                    if test_user is not None:
                        request("/api/user/" + urllib.parse.quote(test_username),
                            token=token, method="DELETE")
                        deleted = True
                if not deleted:
                    raise RuntimeError("Temporary Marzban test user was not deleted")

                state = {"inbounds": entries, "hostConfigured": True,
                    "subscriptionFetched": subscription_fetched,
                    "endpointReachable": active, "testUserDeleted": deleted,
                    "testedAt": datetime.datetime.now(datetime.timezone.utc).isoformat()}
                os.makedirs("/var/lib/moonvpn", mode=0o700, exist_ok=True)
                with open("/var/lib/moonvpn/marzban-provisioning.json", "w") as output:
                    json.dump(state, output)
                os.chmod("/var/lib/moonvpn/marzban-provisioning.json", 0o600)
                print("MOON_DELIVERY_EVIDENCE=host,subscription,endpoint,user_deleted")
                PY_MARZBAN

                printf '%s' "${'$'}inbound_spec64" | base64 -d | while IFS='|' read -r name port; do
                  [ -n "${'$'}port" ] || continue
                  if command -v ufw >/dev/null 2>&1 && ufw status | grep -q '^Status: active'; then
                    ufw allow "${'$'}port/tcp" comment 'MoonVPN Marzban inbound'
                    [ "${'$'}name" != 'SHADOWSOCKS_2022' ] || \
                      ufw allow "${'$'}port/udp" comment 'MoonVPN Marzban inbound'
                  fi
                done
            """.trimIndent(),
            timeoutSeconds = 900,
            standardInput = "$domain\n$panelUsername\n$panelPassword\n$inboundSpec64\n"
        )
        return PanelOperationResult(
            success = provision.success,
            message = if (provision.success) {
                "Marzban Plus inbounds, Host Settings and test subscription were configured."
            } else {
                "Marzban was installed, but Plus inbound provisioning failed."
            },
            details = provision.error ?: provision.stderr,
            panelUrl = publicAccess.panelUrl,
            deliveryEvidence = if (provision.success) {
                PanelDeliveryEvidence(
                    inbounds = requestedInbounds,
                    hostConfigured = true,
                    subscriptionFetched = true,
                    endpointReachable = true,
                    testUserDeleted = true
                )
            } else {
                null
            }
        )
    }

    override suspend fun verify(
        server: ServerConnectionInfo
    ): PanelOperationResult {
        val plan = try {
            MarzbanPostInstallPlanFactory.create(
                rawDomain = server.domain.orEmpty(),
                email = server.email.orEmpty()
            )
        } catch (error: IllegalArgumentException) {
            return PanelOperationResult(
                success = false,
                message = "Marzban public access could not be configured.",
                details = error.message.orEmpty()
            )
        }
        val dnsCheck = executor.executeDetailedAsRoot(
            server = server,
            command = plan.dnsCheckCommand,
            timeoutSeconds = 60
        )
        if (!dnsCheck.success) {
            return PanelOperationResult(
                success = false,
                message = "Marzban DNS verification failed.",
                details = dnsCheck.error ?: dnsCheck.stderr,
                panelUrl = PanelType.MARZBAN.publicUrl(plan.domain)
            )
        }

        // Certificate preparation is deliberately its own resumable SSH step.
        // A slow Ubuntu mirror or a mobile disconnect must not force Nginx and
        // dashboard verification to repeat inside one long 15-minute command.
        val certificate = executor.executeDetailedAsRoot(
            server = server,
            command = plan.issueCertificateCommand,
            timeoutSeconds = 1_200
        )
        if (!certificate.success) {
            return PanelOperationResult(
                success = false,
                message = "Marzban TLS certificate preparation failed.",
                details = certificate.error ?: certificate.stderr,
                panelUrl = PanelType.MARZBAN.publicUrl(plan.domain)
            )
        }

        val publicAccess = executor.executeDetailedAsRoot(
            server = server,
            command = """
                set -eu
                exec 9>/var/lock/moonvpn-marzban-operation.lock
                flock -w 20 9 || {
                  echo 'Another MoonVPN Marzban task is still running. Wait a little, then continue from the saved step.' >&2
                  exit 75
                }
                IFS= read -r public_domain
                env_file=/opt/marzban/.env
                remove_stopped_conflict() {
                  container_id=${'$'}(docker ps -aq --filter name='^/marzban-marzban-1$' | head -n 1 || true)
                  [ -n "${'$'}container_id" ] || return 0
                  running=${'$'}(docker inspect -f '{{.State.Running}}' "${'$'}container_id" 2>/dev/null || echo false)
                  if [ "${'$'}running" != true ]; then
                    docker rm -f "${'$'}container_id" >/dev/null 2>&1 || true
                  fi
                }
                ensure_marzban_started() {
                  if docker ps -q --filter name='^/marzban-marzban-1$' | grep -q .; then
                    return 0
                  fi
                  remove_stopped_conflict
                  if [ -f /opt/marzban/docker-compose.yml ]; then
                    (cd /opt/marzban && timeout 120s docker compose up -d --remove-orphans) >/dev/null 2>&1 || true
                  elif command -v marzban >/dev/null 2>&1; then
                    timeout 120s marzban up -n >/dev/null 2>&1 || true
                  fi
                }
                restart_marzban_once() {
                  if docker ps -q --filter name='^/marzban-marzban-1$' | grep -q .; then
                    timeout 90s docker restart marzban-marzban-1 >/dev/null 2>&1 || true
                  else
                    ensure_marzban_started
                  fi
                }
                ensure_nginx_ready() {
                  nginx -t
                  systemctl enable --now nginx
                  systemctl reload nginx 2>/dev/null || true
                  for attempt in ${'$'}(seq 1 30); do
                    if ss -lnt | awk '{print ${'$'}4}' | grep -Eq '(^|:|\\])443${'$'}'; then
                      return 0
                    fi
                    systemctl restart nginx
                    sleep 1
                  done
                  echo 'Nginx HTTPS listener did not become ready after reload/restart.' >&2
                  ss -lntp >&2 || true
                  systemctl --no-pager status nginx >&2 || true
                  return 1
                }
                wait_marzban_api() {
                  for attempt in ${'$'}(seq 1 90); do
                    curl -fsS --max-time 5 http://127.0.0.1:8000/openapi.json >/dev/null 2>&1 && return 0
                    ensure_marzban_started
                    sleep 2
                  done
                  echo 'Marzban local API did not become ready before public HTTPS verification.' >&2
                  docker logs --tail 120 marzban-marzban-1 >&2 || true
                  return 1
                }
                sed -i \
                  '/^[#[:space:]]*UVICORN_HOST[[:space:]]*=/d;
                   /^[#[:space:]]*UVICORN_PORT[[:space:]]*=/d;
                   /^[#[:space:]]*UVICORN_SSL_CERTFILE[[:space:]]*=/d;
                   /^[#[:space:]]*UVICORN_SSL_KEYFILE[[:space:]]*=/d;
                   /^[#[:space:]]*XRAY_SUBSCRIPTION_URL_PREFIX[[:space:]]*=/d' \
                  "${'$'}env_file"
                printf 'UVICORN_HOST=127.0.0.1\nUVICORN_PORT=8000\n' >> "${'$'}env_file"
                printf 'XRAY_SUBSCRIPTION_URL_PREFIX=https://%s\n' \
                  "${'$'}public_domain" >> "${'$'}env_file"

                {
                  printf '%s\n' 'server {'
                  printf '%s\n' '    listen 80;'
                  printf '    server_name %s;\n' "${'$'}public_domain"
                  printf '%s\n' '    location ^~ /.well-known/acme-challenge/ {'
                  printf '%s\n' '        root /var/www/moonvpn-acme;'
                  printf '%s\n' '    }'
                  printf '%s\n' '    location / { return 301 https://${'$'}host${'$'}request_uri; }'
                  printf '%s\n' '}'
                  printf '%s\n' 'server {'
                  printf '%s\n' '    listen 443 ssl;'
                  printf '    server_name %s;\n' "${'$'}public_domain"
                  printf '    ssl_certificate /var/lib/marzban/certs/%s.cer;\n' "${'$'}public_domain"
                  printf '    ssl_certificate_key /var/lib/marzban/certs/%s.cer.key;\n' "${'$'}public_domain"
                  printf '%s\n' '    location = / { return 302 /dashboard/; }'
                  printf '%s\n' '    location / {'
                  printf '%s\n' '        proxy_pass http://127.0.0.1:8000;'
                  printf '%s\n' '        proxy_http_version 1.1;'
                  printf '%s\n' '        proxy_set_header Host ${'$'}host;'
                  printf '%s\n' '        proxy_set_header X-Real-IP ${'$'}remote_addr;'
                  printf '%s\n' '        proxy_set_header X-Forwarded-For ${'$'}proxy_add_x_forwarded_for;'
                  printf '%s\n' '        proxy_set_header X-Forwarded-Proto https;'
                  printf '%s\n' '        proxy_set_header Upgrade ${'$'}http_upgrade;'
                  printf '%s\n' '        proxy_set_header Connection "upgrade";'
                  printf '%s\n' '    }'
                  printf '%s\n' '}'
                } > /etc/nginx/sites-available/moonvpn-marzban.conf
                ln -sfn /etc/nginx/sites-available/moonvpn-marzban.conf \
                  /etc/nginx/sites-enabled/moonvpn-marzban.conf
                rm -f /etc/nginx/sites-enabled/default
                ensure_nginx_ready
                restart_marzban_once
                wait_marzban_api
                ensure_nginx_ready
                if command -v ufw >/dev/null 2>&1 && ufw status | grep -q '^Status: active'; then
                  ufw allow 80/tcp comment 'MoonVPN Marzban HTTP'
                  ufw allow 443/tcp comment 'MoonVPN Marzban HTTPS'
                fi
                for attempt in ${'$'}(seq 1 90); do
                  if curl -fsS --max-time 10 \
                    --resolve "${'$'}public_domain:443:127.0.0.1" \
                    "https://${'$'}public_domain/dashboard/" >/dev/null; then
                    break
                  fi
                  ensure_nginx_ready
                  wait_marzban_api
                  [ "${'$'}attempt" -lt 90 ] || {
                    echo 'Marzban public HTTPS dashboard did not become reachable through local Nginx.' >&2
                    curl -vkI --max-time 10 \
                      --resolve "${'$'}public_domain:443:127.0.0.1" \
                      "https://${'$'}public_domain/dashboard/" >&2 || true
                    exit 1
                  }
                  sleep 2
                done
                command -v marzban >/dev/null
                test -f /opt/marzban/.env
                test -d /var/lib/marzban
                marzban status
                ${plan.verifyCommand}
            """.trimIndent(),
            timeoutSeconds = 600,
            standardInput = "${plan.domain}\n"
        )

        return PanelOperationResult(
            success = publicAccess.success,
            message =
                if (publicAccess.success) {
                    "Marzban Plus access, HTTPS dashboard and service status were verified."
                } else {
                    "Marzban public HTTPS dashboard verification failed."
                },
            details = publicAccess.error ?: publicAccess.stderr,
            panelUrl = PanelType.MARZBAN.publicUrl(plan.domain)
        )
    }

    override suspend fun rollback(
        server: ServerConnectionInfo,
        backup: PanelBackup
    ): PanelOperationResult {
        val archive = backup.remoteArchive
            ?: return PanelOperationResult(
                success = false,
                message = "No previous installation existed; automatic rollback was skipped."
            )

        if (!archive.matches(
                Regex("^/var/backups/moonvpn/marzban-[0-9]{8}T[0-9]{6}Z\\.tar\\.gz$")
            )
        ) {
            return PanelOperationResult(
                success = false,
                message = "Backup archive path failed validation."
            )
        }

        val result = executor.executeDetailedAsRoot(
            server = server,
            command = """
                set -eu
                test -f "$archive"
                tar -C / -xzf "$archive"
                if command -v marzban >/dev/null 2>&1; then
                  if command -v docker >/dev/null 2>&1 && docker ps --format '{{.Names}}' | grep -qx 'marzban-marzban-1'; then
                    timeout 90s docker restart marzban-marzban-1 || true
                  elif command -v docker >/dev/null 2>&1 && docker compose version >/dev/null 2>&1 && test -d /opt/marzban; then
                    cd /opt/marzban
                    docker compose up -d --remove-orphans || true
                  else
                    marzban up -n || true
                  fi
                fi
            """.trimIndent()
        )

        return PanelOperationResult(
            success = result.success,
            message =
                if (result.success) {
                    "Previous Marzban files were restored."
                } else {
                    "Automatic rollback failed; the backup was preserved at $archive."
                },
            details = result.error ?: result.stderr
        )
    }
}
