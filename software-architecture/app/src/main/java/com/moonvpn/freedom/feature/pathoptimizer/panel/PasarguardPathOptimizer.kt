package com.moonvpn.freedom.feature.pathoptimizer.panel

import com.moonvpn.freedom.data.model.ServerInfo
import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.feature.pathoptimizer.model.PanelTuningReceipt
import org.json.JSONObject

class PasarguardPathOptimizer(
    private val executor: SshCommandExecutor = SshCommandExecutor()
) : PanelPathOptimizer {
    override fun supports(panelName: String): Boolean {
        val normalized = panelName.lowercase().filter(Char::isLetterOrDigit)
        return normalized.contains("pasarguard") || normalized.contains("پاسارگارد")
    }

    override suspend fun apply(
        serverInfo: ServerInfo,
        server: ServerConnectionInfo,
        runId: String,
        bbrAvailable: Boolean
    ): PanelTuningReceipt {
        require(runId.matches(Regex("^[A-Za-z0-9_-]{1,80}$")))
        val owner = serverInfo.panelUsername.trim()
        val password = serverInfo.panelPassword
        require(owner.isNotBlank() && password.isNotBlank()) {
            "PasarGuard panel credentials are required for safe Core optimization."
        }
        val bbrFlag = if (bbrAvailable) "1" else "0"
        val result = executor.executeDetailedAsRoot(
            server = server,
            command = """
                set -euo pipefail
                IFS= read -r moon_owner
                IFS= read -r moon_password
                export MOON_PG_OWNER="${'$'}moon_owner"
                export MOON_PG_PASSWORD="${'$'}moon_password"
                export MOON_RUN_ID='$runId'
                export MOON_BBR_AVAILABLE='$bbrFlag'
                python3 - <<'PY_MOON_PG_TUNE'
                import copy, json, os, pathlib, urllib.error, urllib.parse, urllib.request

                base = "http://127.0.0.1:8100"
                backup_dir = pathlib.Path(
                    "/var/backups/moonvpn/path-optimizer",
                    os.environ["MOON_RUN_ID"],
                    "pasarguard"
                )
                backup_dir.mkdir(parents=True, exist_ok=True)
                os.chmod(backup_dir, 0o700)

                def request(path, data=None, token=None, method=None):
                    headers = {}
                    body = None
                    if data is not None:
                        body = json.dumps(data, separators=(",", ":")).encode()
                        headers["Content-Type"] = "application/json"
                    if token:
                        headers["Authorization"] = "Bearer " + token
                    req = urllib.request.Request(
                        base + path,
                        data=body,
                        headers=headers,
                        method=method or ("POST" if body is not None else "GET")
                    )
                    try:
                        with urllib.request.urlopen(req, timeout=40) as response:
                            raw = response.read()
                            return json.loads(raw) if raw else {}
                    except urllib.error.HTTPError as error:
                        detail = error.read().decode(errors="replace")[:1200]
                        raise RuntimeError(
                            f"PasarGuard API {req.method} {path} failed: "
                            f"HTTP {error.code}: {detail}"
                        ) from error

                form = urllib.parse.urlencode({
                    "username": os.environ["MOON_PG_OWNER"],
                    "password": os.environ["MOON_PG_PASSWORD"]
                }).encode()
                login_request = urllib.request.Request(
                    base + "/api/admin/token",
                    data=form,
                    headers={"Content-Type": "application/x-www-form-urlencoded"},
                    method="POST"
                )
                with urllib.request.urlopen(login_request, timeout=40) as response:
                    token = json.loads(response.read())["access_token"]

                response = request("/api/cores?limit=100", token=token)
                cores = response.get("cores", response if isinstance(response, list) else [])
                if not cores:
                    cores = [request("/api/core/1", token=token)]

                udp_networks = {"udp", "kcp", "mkcp", "quic", "hysteria"}
                tcp_networks = {
                    "", "tcp", "raw", "ws", "websocket", "grpc",
                    "xhttp", "httpupgrade", "http"
                }
                bbr = os.environ["MOON_BBR_AVAILABLE"] == "1"
                saved = []
                changed_total = 0

                def signature(config):
                    result = []
                    for section in ("inbounds", "outbounds"):
                        for item in config.get(section) or []:
                            result.append((
                                section,
                                item.get("tag"),
                                item.get("port"),
                                item.get("protocol")
                            ))
                    return result

                def tune_item(item):
                    stream = item.get("streamSettings")
                    if not isinstance(stream, dict):
                        return False
                    network = str(stream.get("network") or "").lower()
                    if network in udp_networks or network not in tcp_networks:
                        return False
                    sockopt = stream.get("sockopt")
                    if not isinstance(sockopt, dict):
                        sockopt = {}
                        stream["sockopt"] = sockopt
                    before = copy.deepcopy(sockopt)
                    sockopt.setdefault("tcpKeepAliveIdle", 60)
                    sockopt.setdefault("tcpKeepAliveInterval", 15)
                    sockopt.setdefault("tcpUserTimeout", 15000)
                    if bbr:
                        sockopt.setdefault("tcpcongestion", "bbr")
                    # tcpFastOpen is intentionally not forced. Some filtered
                    # paths and middleboxes fail or reset TFO handshakes.
                    return before != sockopt

                def core_payload(core):
                    return {
                        "name": core.get("name"),
                        "type": core.get("type"),
                        "config": core.get("config") or {},
                        "exclude_inbound_tags": list(
                            core.get("exclude_inbound_tags") or []
                        ),
                        "fallbacks_inbound_tags": list(
                            core.get("fallbacks_inbound_tags") or []
                        )
                    }

                try:
                    for summary in cores:
                        core_id = summary.get("id")
                        if core_id is None:
                            continue
                        core = request(f"/api/core/{core_id}", token=token)
                        config = core.get("config")
                        if not isinstance(config, dict):
                            continue
                        backup_file = backup_dir / f"core-{core_id}.json"
                        backup_file.write_text(
                            json.dumps(core, ensure_ascii=False, indent=2),
                            encoding="utf-8"
                        )
                        os.chmod(backup_file, 0o600)
                        saved.append((core_id, core, signature(config)))
                        changed = 0
                        for section in ("inbounds", "outbounds"):
                            for item in config.get(section) or []:
                                if isinstance(item, dict) and tune_item(item):
                                    changed += 1
                        if not changed:
                            continue
                        request(
                            f"/api/core/{core_id}?restart_nodes=true",
                            core_payload(core),
                            token=token,
                            method="PUT"
                        )
                        verified = request(f"/api/core/{core_id}", token=token)
                        if signature(verified.get("config") or {}) != signature(config):
                            raise RuntimeError(
                                f"Core {core_id} listener signature changed unexpectedly"
                            )
                        changed_total += changed
                except Exception:
                    for core_id, original, _ in reversed(saved):
                        try:
                            request(
                                f"/api/core/{core_id}?restart_nodes=true",
                                core_payload(original),
                                token=token,
                                method="PUT"
                            )
                        except Exception:
                            pass
                    raise

                result = {
                    "backupDirectory": str(backup_dir) if saved else None,
                    "changedItems": changed_total,
                    "message": (
                        "PasarGuard Core sockopt settings were updated and verified."
                        if changed_total else
                        "No compatible PasarGuard TCP stream required a change."
                    )
                }
                print("MOON_PANEL_RESULT=" + json.dumps(result, separators=(",", ":")))
                PY_MOON_PG_TUNE
            """.trimIndent(),
            timeoutSeconds = 240,
            standardInput = "$owner\n$password\n"
        )
        check(result.success) {
            result.error ?: result.stderr.ifBlank { "PasarGuard Core optimization failed." }
        }
        val raw = result.stdout.lineSequence()
            .lastOrNull { it.startsWith("MOON_PANEL_RESULT=") }
            ?.substringAfter('=')
            ?: error("PasarGuard optimizer returned no result.")
        val json = JSONObject(raw)
        val backup = json.optString("backupDirectory")
            .takeIf { it.isNotBlank() && it != "null" }
        backup?.let(::validateBackup)
        return PanelTuningReceipt(
            panelName = "PasarGuard",
            backupDirectory = backup,
            changedItems = json.optInt("changedItems"),
            message = json.optString("message")
        )
    }

    override suspend fun rollback(
        serverInfo: ServerInfo,
        server: ServerConnectionInfo,
        receipt: PanelTuningReceipt
    ) {
        val backup = receipt.backupDirectory ?: return
        validateBackup(backup)
        val owner = serverInfo.panelUsername.trim()
        val password = serverInfo.panelPassword
        val result = executor.executeDetailedAsRoot(
            server = server,
            command = """
                set -euo pipefail
                IFS= read -r moon_owner
                IFS= read -r moon_password
                export MOON_PG_OWNER="${'$'}moon_owner"
                export MOON_PG_PASSWORD="${'$'}moon_password"
                export MOON_PG_BACKUP='$backup'
                python3 - <<'PY_MOON_PG_ROLLBACK'
                import json, os, pathlib, urllib.parse, urllib.request
                base = "http://127.0.0.1:8100"
                directory = pathlib.Path(os.environ["MOON_PG_BACKUP"])

                form = urllib.parse.urlencode({
                    "username": os.environ["MOON_PG_OWNER"],
                    "password": os.environ["MOON_PG_PASSWORD"]
                }).encode()
                req = urllib.request.Request(
                    base + "/api/admin/token",
                    data=form,
                    headers={"Content-Type": "application/x-www-form-urlencoded"},
                    method="POST"
                )
                with urllib.request.urlopen(req, timeout=40) as response:
                    token = json.loads(response.read())["access_token"]

                def put(core):
                    payload = {
                        "name": core.get("name"),
                        "type": core.get("type"),
                        "config": core.get("config") or {},
                        "exclude_inbound_tags": list(
                            core.get("exclude_inbound_tags") or []
                        ),
                        "fallbacks_inbound_tags": list(
                            core.get("fallbacks_inbound_tags") or []
                        )
                    }
                    body = json.dumps(payload, separators=(",", ":")).encode()
                    request = urllib.request.Request(
                        base + f"/api/core/{core['id']}?restart_nodes=true",
                        data=body,
                        headers={
                            "Authorization": "Bearer " + token,
                            "Content-Type": "application/json"
                        },
                        method="PUT"
                    )
                    with urllib.request.urlopen(request, timeout=60) as response:
                        response.read()

                files = sorted(directory.glob("core-*.json"), reverse=True)
                if not files:
                    raise RuntimeError("No PasarGuard Core backup exists")
                for path in files:
                    put(json.loads(path.read_text(encoding="utf-8")))
                print("MOON_PANEL_ROLLBACK=ok")
                PY_MOON_PG_ROLLBACK
            """.trimIndent(),
            timeoutSeconds = 240,
            standardInput = "$owner\n$password\n"
        )
        check(result.success) {
            result.error ?: result.stderr.ifBlank { "PasarGuard Core rollback failed." }
        }
    }

    private fun validateBackup(path: String) {
        require(
            path.matches(
                Regex("^/var/backups/moonvpn/path-optimizer/[A-Za-z0-9_-]{1,80}/pasarguard$")
            )
        ) { "PasarGuard backup path failed validation." }
    }
}
