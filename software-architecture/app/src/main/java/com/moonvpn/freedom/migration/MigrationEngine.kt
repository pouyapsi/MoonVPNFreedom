package com.moonvpn.freedom.migration

import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.installer.PanelOperationResult
import com.moonvpn.freedom.installer.PanelType

class MigrationEngine(
    private val executor: SshCommandExecutor = SshCommandExecutor()
) {
    suspend fun migrate(
        source: PanelType,
        target: PanelType,
        server: ServerConnectionInfo,
        backup: SelectedBackup?
    ): PanelOperationResult {
        val route = MigrationCatalog.route(source, target)
            ?: return PanelOperationResult(false, "This migration route is not officially supported.")
        if (!route.automated) {
            return PanelOperationResult(false, "This official route requires a manual restore in the panel.")
        }
        if (route.input == MigrationInput.LIVE_API) {
            return PanelOperationResult(
                false,
                "Live API migration requires a destination API token before execution."
            )
        }
        if (source == PanelType.MARZBAN && target == PanelType.PASARGUARD) {
            val selected = backup
                ?: return PanelOperationResult(false, "A validated Marzban backup is required.")
            if (!selected.inspection.valid || selected.inspection.detectedPanel != PanelType.MARZBAN) {
                return PanelOperationResult(false, "Backup validation or source-panel check failed.")
            }
            val remote = selected.remotePath
                ?: return PanelOperationResult(false, "Backup must be uploaded to the server first.")
            if (!remote.matches(Regex("^/var/backups/moonvpn/[A-Za-z0-9._/-]+$"))) {
                return PanelOperationResult(false, "Remote backup path failed validation.")
            }
            if (selected.inspection.kind != BackupKind.SQLITE) {
                return PanelOperationResult(
                    false,
                    "Automated Marzban to PasarGuard import currently requires the SQLite database file."
                )
            }
            val panelUsername = server.panelUsername?.takeIf(String::isNotBlank)
                ?: return PanelOperationResult(false, "PasarGuard owner username is required.")
            val panelPassword = server.panelPassword?.takeIf(String::isNotBlank)
                ?: return PanelOperationResult(false, "PasarGuard owner password is required.")
            val domain = server.domain?.trim()?.lowercase()?.takeIf(String::isNotBlank)
                ?: return PanelOperationResult(false, "A public domain is required.")
            val result = executor.executeDetailedAsRoot(
                server,
                """
                    set -euo pipefail
                    IFS= read -r panel_username
                    IFS= read -r panel_password
                    IFS= read -r public_domain
                    export MOON_PG_OWNER="${'$'}panel_username"
                    export MOON_PG_PASSWORD="${'$'}panel_password"
                    export MOON_PG_DOMAIN="${'$'}public_domain"
                    test -f "$remote"
                    test -d /var/lib/pasarguard
                    test "$(head -c 16 "$remote")" = "SQLite format 3"
                    mkdir -p /var/backups/moonvpn
                    stamp=${'$'}(date -u +%Y%m%dT%H%M%SZ)
                    destination_backup="/var/backups/moonvpn/pasarguard-before-migration-${'$'}stamp.sqlite3"
                    cp -a /var/lib/pasarguard/db.sqlite3 "${'$'}destination_backup"
                    chmod 600 "${'$'}destination_backup"
                    sha256sum "${'$'}destination_backup" > "${'$'}destination_backup.sha256"

                    source_users=${'$'}(python3 - "$remote" <<'PY'
                    import sqlite3, sys
                    db = sqlite3.connect("file:" + sys.argv[1] + "?mode=ro", uri=True)
                    required = {"admins", "users", "hosts", "inbounds", "alembic_version"}
                    tables = {r[0] for r in db.execute(
                        "select name from sqlite_master where type='table'")}
                    if not required <= tables:
                        raise SystemExit("The SQLite file is not a supported Marzban database")
                    print(db.execute("select count(*) from users").fetchone()[0])
                    PY
                    )

                    restore_destination() {
                      cd /opt/pasarguard && docker compose down >/dev/null 2>&1 || true
                      cp -a "${'$'}destination_backup" /var/lib/pasarguard/db.sqlite3
                      cd /opt/pasarguard && docker compose up -d >/dev/null 2>&1 || true
                    }
                    trap restore_destination ERR

                    systemctl stop pg-node-service 2>/dev/null || true
                    docker stop node >/dev/null 2>&1 || true
                    cd /opt/pasarguard
                    docker compose down
                    install -m 600 "$remote" /var/lib/pasarguard/db.sqlite3
                    docker compose up -d

                    for attempt in ${'$'}(seq 1 60); do
                      curl -fsS http://127.0.0.1:8100/ >/dev/null 2>&1 && break
                      sleep 2
                    done
                    curl -fsS http://127.0.0.1:8100/ >/dev/null

                    python3 - "${'$'}source_users" <<'PY'
                    import sqlite3, sys
                    db = sqlite3.connect("/var/lib/pasarguard/db.sqlite3")
                    required = {
                        "admins", "users", "hosts", "groups", "core_configs",
                        "settings", "users_groups_association"
                    }
                    tables = {r[0] for r in db.execute(
                        "select name from sqlite_master where type='table'")}
                    assert required <= tables, "PasarGuard schema upgrade is incomplete"
                    assert db.execute("select count(*) from users").fetchone()[0] == int(sys.argv[1])
                    assert db.execute("select count(*) from admins").fetchone()[0] > 0
                    ungrouped = db.execute(
                        "select count(*) from users u where not exists "
                        "(select 1 from users_groups_association ug where ug.user_id=u.id)"
                    ).fetchone()[0]
                    assert ungrouped == 0, "Migrated users are not assigned to inbound groups"
                    assert db.execute("pragma integrity_check").fetchone()[0] == "ok"
                    PY

                    python3 - <<'PY'
                    import json, os, socket, urllib.parse, urllib.request
                    base = "http://127.0.0.1:8100"
                    def call(path, method="GET", data=None, token=None, form=False):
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
                        req = urllib.request.Request(base + path, data=body,
                                                     headers=headers, method=method)
                        with urllib.request.urlopen(req, timeout=20) as response:
                            return json.load(response)
                    token = call("/api/admin/token", "POST", {
                        "username": os.environ["MOON_PG_OWNER"],
                        "password": os.environ["MOON_PG_PASSWORD"]
                    }, form=True)["access_token"]
                    settings = call("/api/settings", token=token)
                    settings["subscription"]["url_prefix"] = (
                        "https://" + os.environ["MOON_PG_DOMAIN"])
                    call("/api/settings", "PUT", settings, token)

                    # During parallel verification Marzban may still own 1080.
                    # Move the migrated core and Host together to a known free
                    # port; a later explicit cut-over may restore the old port.
                    with socket.socket() as probe:
                        occupied = probe.connect_ex(("127.0.0.1", 1080)) == 0
                    desired_port = 2080 if occupied else 1080
                    cores = call("/api/cores", token=token)["cores"]
                    core = cores[0]
                    for inbound in core["config"].get("inbounds", []):
                        if inbound.get("tag") == "Shadowsocks TCP":
                            inbound["port"] = desired_port
                    core_payload = {k: core[k] for k in (
                        "name", "config", "type", "exclude_inbound_tags",
                        "fallbacks_inbound_tags")}
                    call("/api/core/1?restart_nodes=false", "PUT",
                         core_payload, token)
                    for host in call("/api/hosts", token=token):
                        host_id = host.pop("id")
                        if host.get("inbound_tag") == "Shadowsocks TCP":
                            host["port"] = desired_port
                            host["status"] = ["active"]
                            host["address"] = [os.environ["MOON_PG_DOMAIN"]]
                        call("/api/host/" + str(host_id), "PUT", host, token)

                    key_path = "/var/lib/pasarguard/moonvpn-node-api-key"
                    cert_path = "/var/lib/pg-node/certs/ssl_cert.pem"
                    if os.path.exists(key_path) and os.path.exists(cert_path):
                        existing = call("/api/nodes", token=token)["nodes"]
                        if not existing:
                            node = {
                                "name": "Moon Local Node", "address": "127.0.0.1",
                                "port": 62050, "api_port": 62051,
                                "usage_coefficient": 1.0, "connection_type": "rest",
                                "server_ca": open(cert_path, encoding="utf-8").read(),
                                "keep_alive": 60, "core_config_id": core["id"],
                                "api_key": open(key_path, encoding="utf-8").read().strip(),
                                "data_limit": 0,
                                "data_limit_reset_strategy": "no_reset",
                                "reset_time": -1, "default_timeout": 10,
                                "internal_timeout": 15, "proxy_url": ""
                            }
                            call("/api/node", "POST", node, token)
                    PY

                    systemctl start pg-node-service 2>/dev/null || true
                    docker start node >/dev/null 2>&1 || true
                    python3 - <<'PY'
                    import base64, json, os, time, urllib.parse, urllib.request
                    base = "http://127.0.0.1:8100"
                    form = urllib.parse.urlencode({
                        "username": os.environ["MOON_PG_OWNER"],
                        "password": os.environ["MOON_PG_PASSWORD"]
                    }).encode()
                    req = urllib.request.Request(
                        base + "/api/admin/token", data=form,
                        headers={"Content-Type": "application/x-www-form-urlencoded"})
                    token = json.load(urllib.request.urlopen(req, timeout=20))["access_token"]
                    headers = {"Authorization": "Bearer " + token}
                    for _ in range(30):
                        nodes = json.load(urllib.request.urlopen(
                            urllib.request.Request(base + "/api/nodes", headers=headers),
                            timeout=20))["nodes"]
                        if nodes and nodes[0]["status"] == "connected":
                            break
                        time.sleep(2)
                    else:
                        raise SystemExit("PasarGuard Node did not become connected")
                    users = json.load(urllib.request.urlopen(
                        urllib.request.Request(base + "/api/users", headers=headers),
                        timeout=20))["users"]
                    if users:
                        username = urllib.parse.quote(users[0]["username"], safe="")
                        user = json.load(urllib.request.urlopen(
                            urllib.request.Request(base + "/api/user/" + username,
                                                  headers=headers), timeout=20))
                        sub = urllib.request.Request(
                            user["subscription_url"],
                            headers={"User-Agent": "v2rayNG"})
                        body = urllib.request.urlopen(sub, timeout=20).read()
                        if not body:
                            raise SystemExit("Migrated subscription is empty")
                        decoded = base64.b64decode(body + b"===")
                        if os.environ["MOON_PG_DOMAIN"].encode() not in decoded:
                            raise SystemExit("Migrated subscription uses the wrong host")
                    PY
                    trap - ERR
                    echo "MOONVPN_MIGRATION_BACKUP=${'$'}destination_backup"
                """.trimIndent(),
                timeoutSeconds = 600,
                standardInput = "$panelUsername\n$panelPassword\n$domain\n"
            )
            return PanelOperationResult(
                result.success,
                if (result.success) "Marzban database migrated to PasarGuard."
                else "Migration failed; destination pre-migration backup was preserved.",
                result.error ?: result.stderr
            )
        }
        return PanelOperationResult(false, "No executable implementation exists for this route.")
    }
}
