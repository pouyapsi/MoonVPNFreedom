package com.moonvpn.freedom.feature.server

import java.util.Base64

/** Adds/removes 3x-ui host models only; it never runs the panel installer. */
internal object ThreeXUiDomainRoutesScript {
    fun build(topology: ServerDomainTopology): String {
        val direct64 = encode(topology.direct.joinToString("\n") { "${it.domain}|${it.expectedAddress}" })
        val relay64 = encode(topology.relay.joinToString("\n") { "${it.domain}|${it.expectedAddress}" })
        return """
            set -euo pipefail
            exec 9>/var/lock/moongate-3x-domain-routes.lock
            flock -n 9 || { echo 'Another domain-route update is running.' >&2; exit 1; }
            test -s /etc/x-ui/x-ui.db
            test -s /etc/x-ui/install-result.env
            test -s /var/lib/moonvpn/3x-ui-provisioning.json
            set +u; . /etc/x-ui/install-result.env; set -u
            test -n "${'$'}{XUI_PANEL_PORT:-}"; test -n "${'$'}{XUI_WEB_BASE_PATH:-}"
            test -n "${'$'}{XUI_API_TOKEN:-}"
            export MOON_DIRECT_ROUTES64='$direct64'
            export MOON_RELAY_ROUTES64='$relay64'
            export MOON_XUI_BASE="https://127.0.0.1:${'$'}XUI_PANEL_PORT/${'$'}{XUI_WEB_BASE_PATH#/}"
            export MOON_XUI_TOKEN="${'$'}XUI_API_TOKEN"

            timeout 40s python3 - <<'PY_DNS'
            import base64, os, socket
            for variable, label in (("MOON_DIRECT_ROUTES64", "direct"),
                                    ("MOON_RELAY_ROUTES64", "Relay")):
                raw = base64.b64decode(os.environ[variable]).decode("utf-8")
                for line in raw.splitlines():
                    domain, expected = line.rsplit("|", 1)
                    addresses = {item[4][0] for item in socket.getaddrinfo(
                        domain, None, socket.AF_INET, socket.SOCK_STREAM)}
                    if expected not in addresses:
                        raise RuntimeError(
                            f"DNS for {label} domain {domain} must point to {expected}; "
                            f"current IPv4: {', '.join(sorted(addresses)) or 'none'}")
            PY_DNS

            backup=${'$'}(mktemp /var/backups/moonvpn/3x-domain-routes-XXXXXXXX.db)
            chmod 600 "${'$'}backup"
            python3 - "${'$'}backup" <<'PY_BACKUP'
            import sqlite3, sys
            with sqlite3.connect("file:/etc/x-ui/x-ui.db?mode=ro", uri=True) as source:
                with sqlite3.connect(sys.argv[1]) as destination:
                    source.backup(destination)
            PY_BACKUP
            committed=0
            rollback() {
              code=${'$'}?
              if [ "${'$'}committed" -eq 0 ]; then
                systemctl stop x-ui 2>/dev/null || true
                python3 - "${'$'}backup" <<'PY_RESTORE'
            import sqlite3, sys
            with sqlite3.connect(sys.argv[1]) as source:
                with sqlite3.connect("/etc/x-ui/x-ui.db") as destination:
                    source.backup(destination)
            PY_RESTORE
                systemctl start x-ui 2>/dev/null || true
              fi
              exit "${'$'}code"
            }
            trap rollback EXIT

            python3 - <<'PY_ROUTES'
            import base64, hashlib, json, os, pathlib, ssl, urllib.parse, urllib.request
            base = os.environ["MOON_XUI_BASE"].rstrip("/")
            token = os.environ["MOON_XUI_TOKEN"]
            context = ssl._create_unverified_context()

            def decode(name):
                raw = base64.b64decode(os.environ[name]).decode("utf-8")
                return [line.rsplit("|", 1)[0] for line in raw.splitlines() if line.strip()]

            requested = {"Direct": decode("MOON_DIRECT_ROUTES64"),
                         "Relay": decode("MOON_RELAY_ROUTES64")}

            def api(path, data=None):
                body = None if data is None else json.dumps(data, separators=(",", ":")).encode()
                request = urllib.request.Request(
                    base + path, data=body,
                    headers={"Authorization": "Bearer " + token,
                             "Content-Type": "application/json"},
                    method="POST" if body is not None else "GET")
                with urllib.request.urlopen(request, context=context, timeout=45) as response:
                    result = json.load(response)
                if result.get("success") is False:
                    raise RuntimeError(result.get("msg") or path + " failed")
                return result

            def host_values(row):
                values = row.get("hosts")
                if isinstance(values, list):
                    raw_values = [str(value).strip() for value in values if str(value).strip()]
                else:
                    value = str(row.get("address") or "").strip()
                    raw_values = [value] if value else []

                normalized = []
                for value in raw_values:
                    try:
                        hostname = urllib.parse.urlsplit("//" + value).hostname
                    except ValueError:
                        hostname = None
                    normalized.append((hostname or value).rstrip(".").lower())
                return normalized

            def payload(template, inbound_id, remark, domain, disabled=False):
                return {
                    "inboundIds": [int(inbound_id)],
                    "remark": remark,
                    "serverDescription": "MoonGate additional route",
                    "isDisabled": disabled,
                    "isHidden": False,
                    "hosts": [domain],
                    "port": int(template.get("port") or 0),
                    "security": template.get("security") or "same",
                    "sni": template.get("sni") or "",
                    "hostHeader": template.get("hostHeader") or "",
                    "path": template.get("path") or "",
                    "alpn": template.get("alpn") or [],
                    "fingerprint": template.get("fingerprint") or "",
                    "overrideSniFromAddress": False,
                    "keepSniBlank": bool(template.get("keepSniBlank")),
                    "allowInsecure": bool(template.get("allowInsecure")),
                    "tags": ["MOONVPN", "DOMAIN_ALIAS"],
                }

            rows = api("/panel/api/inbounds/list").get("obj") or []
            managed = [row for row in rows if str(row.get("remark") or "").startswith(("MoonGate ", "MoonVPN "))]
            if not managed:
                raise RuntimeError("No MoonGate-managed 3x-ui inbound was found")

            desired_remarks = set()
            for inbound in managed:
                inbound_id = int(inbound["id"])
                hosts = api("/panel/api/hosts/byInbound/" + str(inbound_id)).get("obj") or []
                for role, domains in requested.items():
                    template = next((row for row in hosts if
                        str(row.get("remark") or "").startswith("MoonGate " + role + " ")), None)
                    if template is None:
                        template = next((row for row in hosts if not bool(row.get("isDisabled"))), None)
                    if template is None and domains:
                        raise RuntimeError("3x-ui has no Host template for " + str(inbound.get("remark")))
                    for domain in domains:
                        digest = hashlib.sha256(domain.encode()).hexdigest()[:10]
                        remark = f"MoonGate Alias {role} {inbound_id} {digest}"
                        desired_remarks.add(remark)
                        existing = next((row for row in hosts if row.get("remark") == remark), None)
                        data = payload(template, inbound_id, remark, domain)
                        if existing is None:
                            api("/panel/api/hosts/add", data)
                        else:
                            group_id = existing.get("groupId") or existing.get("group_id")
                            if not group_id:
                                raise RuntimeError("3x-ui returned an alias Host without groupId")
                            api("/panel/api/hosts/update/" + urllib.parse.quote(str(group_id), safe=""), data)

                for existing in hosts:
                    remark = str(existing.get("remark") or "")
                    if not remark.startswith("MoonGate Alias ") or remark in desired_remarks:
                        continue
                    group_id = existing.get("groupId") or existing.get("group_id")
                    values = host_values(existing)
                    if group_id and values:
                        api("/panel/api/hosts/update/" + urllib.parse.quote(str(group_id), safe=""),
                            payload(existing, inbound_id, remark, values[0], disabled=True))

            api("/panel/api/server/restartXrayService", {})
            for inbound in managed:
                hosts = api("/panel/api/hosts/byInbound/" + str(inbound["id"])).get("obj") or []
                for role, domains in requested.items():
                    for domain in domains:
                        found = next((row for row in hosts if domain in host_values(row)
                                      and str(row.get("remark") or "").startswith("MoonGate Alias " + role)
                                      and not bool(row.get("isDisabled"))), None)
                        if found is None:
                            raise RuntimeError("3x-ui did not persist domain route " + domain)

            state = {"version": 1, "directDomains": requested["Direct"],
                     "relayDomains": requested["Relay"]}
            path = pathlib.Path("/var/lib/moonvpn/3x-ui-domain-routes.json")
            temporary = path.with_suffix(".tmp")
            temporary.write_text(json.dumps(state, separators=(",", ":")), encoding="utf-8")
            temporary.chmod(0o600)
            temporary.replace(path)
            PY_ROUTES
            systemctl is-active --quiet x-ui
            committed=1
            trap - EXIT
            printf 'MOON_DOMAIN_ROUTES_VERIFIED=1\n'
        """.trimIndent()
    }

    private fun encode(value: String): String =
        Base64.getEncoder().encodeToString(value.toByteArray(Charsets.UTF_8))
}
