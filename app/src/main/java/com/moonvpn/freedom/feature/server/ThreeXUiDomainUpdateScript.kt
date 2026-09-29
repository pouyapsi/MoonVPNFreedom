package com.moonvpn.freedom.feature.server

internal object ThreeXUiDomainUpdateScript {
    fun build(
        oldDomain: String,
        newDomain: String,
        expectedAddress: String,
        certificateEmail: String
    ): String {
        fun quote(value: String): String {
            require('\n' !in value && '\r' !in value)
            return "'" + value.replace("'", "'\"'\"'") + "'"
        }
        return """
            set -euo pipefail
            exec 9>/var/lock/moongate-3x-domain.lock
            flock -n 9 || { echo 'MOON_DOMAIN_ERROR=Another domain update is running.' >&2; exit 1; }
            old_domain=${quote(oldDomain)}
            new_domain=${quote(newDomain)}
            expected=${quote(expectedAddress)}
            acme_email=${quote(certificateEmail)}
            test -x /usr/local/x-ui/x-ui
            test -s /etc/x-ui/x-ui.db
            test -s /etc/x-ui/install-result.env
            test -s /var/lib/moonvpn/3x-ui-domain
            current_domain=${'$'}(cat /var/lib/moonvpn/3x-ui-domain)
            [ "${'$'}current_domain" = "${'$'}old_domain" ] || {
              echo 'MOON_DOMAIN_ERROR=The saved domain does not match the installed 3x-ui domain.' >&2
              exit 1
            }
            resolved=${'$'}(getent ahostsv4 "${'$'}new_domain" | awk '{print ${'$'}1}' | sort -u || true)
            printf '%s\n' "${'$'}resolved" | grep -Fx "${'$'}expected" >/dev/null || {
              echo "MOON_DOMAIN_ERROR=DNS for ${'$'}new_domain must point to ${'$'}expected before changing the domain." >&2
              exit 1
            }
            if ss -lntH | awk '{print ${'$'}4}' | grep -Eq '(^|:|\\])80${'$'}'; then
              echo 'MOON_DOMAIN_ERROR=TCP port 80 must be free before issuing the new certificate.' >&2
              exit 1
            fi
            command -v certbot >/dev/null || {
              echo 'MOON_DOMAIN_ERROR=Certbot is unavailable; no packages were installed and nothing was changed.' >&2
              exit 1
            }
            certbot certonly --standalone --non-interactive --agree-tos \
              --email "${'$'}acme_email" --preferred-challenges http -d "${'$'}new_domain" >/dev/null
            new_cert="/etc/letsencrypt/live/${'$'}new_domain/fullchain.pem"
            new_key="/etc/letsencrypt/live/${'$'}new_domain/privkey.pem"
            test -s "${'$'}new_cert"; test -s "${'$'}new_key"
            openssl x509 -in "${'$'}new_cert" -noout -checkhost "${'$'}new_domain" >/dev/null

            backup=${'$'}(mktemp -d /var/backups/moonvpn/3x-domain-XXXXXXXX)
            chmod 700 "${'$'}backup"
            export MOON_DOMAIN_BACKUP="${'$'}backup"
            python3 - <<'PY_BACKUP'
            import os, pathlib, shutil, sqlite3
            target = pathlib.Path(os.environ["MOON_DOMAIN_BACKUP"])
            with sqlite3.connect("file:/etc/x-ui/x-ui.db?mode=ro", uri=True) as source:
                with sqlite3.connect(str(target / "panel.db")) as destination:
                    source.backup(destination)
            for source, name in (
                ("/etc/x-ui/install-result.env", "install-result.env"),
                ("/var/lib/moonvpn/3x-ui-domain", "domain"),
                ("/var/lib/moonvpn/3x-ui-provisioning.json", "provisioning.json"),
                ("/var/lib/moonvpn/3x-ui-test-links.json", "test-links.json"),
            ):
                path = pathlib.Path(source)
                if path.is_file():
                    shutil.copy2(path, target / name)
            PY_BACKUP
            chmod 600 "${'$'}backup/panel.db"
            committed=0
            rollback() {
              code=${'$'}?
              if [ "${'$'}committed" -eq 0 ]; then
                systemctl stop x-ui 2>/dev/null || true
                MOON_DOMAIN_BACKUP="${'$'}backup" python3 - <<'PY_RESTORE'
            import os, pathlib, shutil, sqlite3
            source_dir = pathlib.Path(os.environ["MOON_DOMAIN_BACKUP"])
            with sqlite3.connect(str(source_dir / "panel.db")) as source:
                with sqlite3.connect("/etc/x-ui/x-ui.db") as destination:
                    source.backup(destination)
            for name, target in (
                ("install-result.env", "/etc/x-ui/install-result.env"),
                ("domain", "/var/lib/moonvpn/3x-ui-domain"),
                ("provisioning.json", "/var/lib/moonvpn/3x-ui-provisioning.json"),
                ("test-links.json", "/var/lib/moonvpn/3x-ui-test-links.json"),
            ):
                saved = source_dir / name
                if saved.is_file():
                    shutil.copy2(saved, target)
            PY_RESTORE
                systemctl start x-ui 2>/dev/null || true
                echo 'MOON_DOMAIN_ROLLBACK=Previous 3x-ui domain settings were restored.' >&2
              fi
              exit "${'$'}code"
            }
            trap rollback EXIT

            systemctl stop x-ui
            export MOON_OLD_DOMAIN="${'$'}old_domain" MOON_NEW_DOMAIN="${'$'}new_domain"
            export MOON_NEW_CERT="${'$'}new_cert" MOON_NEW_KEY="${'$'}new_key"
            python3 - <<'PY_UPDATE'
            import json, os, pathlib, sqlite3
            old = os.environ["MOON_OLD_DOMAIN"]
            new = os.environ["MOON_NEW_DOMAIN"]
            cert = os.environ["MOON_NEW_CERT"]
            key = os.environ["MOON_NEW_KEY"]

            def replace(value):
                if isinstance(value, dict):
                    return {name: replace(item) for name, item in value.items()}
                if isinstance(value, list):
                    return [replace(item) for item in value]
                if isinstance(value, str):
                    updated = value.replace(old, new)
                    if value.endswith("fullchain.pem") and old in value:
                        updated = cert
                    elif value.endswith("privkey.pem") and old in value:
                        updated = key
                    return updated
                return value

            database = sqlite3.connect("/etc/x-ui/x-ui.db", timeout=30)
            try:
                database.execute("BEGIN IMMEDIATE")
                rows = database.execute(
                    "SELECT id, stream_settings FROM inbounds WHERE remark LIKE 'MoonGate %' OR remark LIKE 'MoonVPN %'"
                ).fetchall()
                for inbound_id, raw in rows:
                    parsed = json.loads(raw or "{}")
                    database.execute(
                        "UPDATE inbounds SET stream_settings = ? WHERE id = ?",
                        (json.dumps(replace(parsed), separators=(",", ":")), inbound_id),
                    )
                host_columns = ("address", "sni", "host_header")
                for column in host_columns:
                    for host_id, raw in database.execute(
                            "SELECT h.id, h." + column + " FROM hosts h "
                            "JOIN inbounds i ON i.id = h.inbound_id "
                            "WHERE (i.remark LIKE 'MoonGate %' OR i.remark LIKE 'MoonVPN %') "
                            "AND h." + column + " IS NOT NULL").fetchall():
                        if not isinstance(raw, str) or old not in raw:
                            continue
                        try:
                            parsed = json.loads(raw)
                            updated = json.dumps(replace(parsed), separators=(",", ":"))
                        except (ValueError, TypeError):
                            updated = raw.replace(old, new)
                        database.execute("UPDATE hosts SET " + column + " = ? WHERE id = ?", (updated, host_id))
                database.commit()
            finally:
                database.close()

            for filename in ("/var/lib/moonvpn/3x-ui-provisioning.json",
                             "/var/lib/moonvpn/3x-ui-test-links.json"):
                path = pathlib.Path(filename)
                if path.is_file():
                    path.write_text(json.dumps(replace(json.loads(path.read_text())), separators=(",", ":")),
                                    encoding="utf-8")
            pathlib.Path("/var/lib/moonvpn/3x-ui-domain").write_text(new + "\n", encoding="utf-8")
            PY_UPDATE
            /usr/local/x-ui/x-ui setting -webCert "${'$'}new_cert" -webCertKey "${'$'}new_key" >/dev/null
            python3 - "${'$'}new_domain" <<'PY_ENV'
            import pathlib, re, sys
            path = pathlib.Path("/etc/x-ui/install-result.env")
            domain = sys.argv[1]
            text = path.read_text(encoding="utf-8")
            text = re.sub(r"^(XUI_ACCESS_URL=https://)[^:/]+",
                          lambda match: match.group(1) + domain, text, flags=re.M)
            path.write_text(text, encoding="utf-8")
            PY_ENV
            systemctl start x-ui
            set +u; . /etc/x-ui/install-result.env; set -u
            web_path="${'$'}{XUI_WEB_BASE_PATH#/}"; web_path="${'$'}{web_path%/}"
            for attempt in ${'$'}(seq 1 45); do
              if curl -fsS --max-time 10 --resolve "${'$'}new_domain:${'$'}XUI_PANEL_PORT:127.0.0.1" \
                "https://${'$'}new_domain:${'$'}XUI_PANEL_PORT/${'$'}web_path/" >/dev/null; then
                break
              fi
              [ "${'$'}attempt" -lt 45 ] || {
                echo 'MOON_DOMAIN_ERROR=The new 3x-ui HTTPS endpoint did not become ready.' >&2
                exit 1
              }
              sleep 1
            done
            systemctl is-active --quiet x-ui
            openssl s_client -connect "127.0.0.1:${'$'}XUI_PANEL_PORT" -servername "${'$'}new_domain" </dev/null 2>/dev/null | \
              openssl x509 -noout -checkhost "${'$'}new_domain" >/dev/null
            grep -Fx "${'$'}new_domain" /var/lib/moonvpn/3x-ui-domain >/dev/null
            python3 - <<'PY_VERIFY'
            import json, socket, sqlite3
            database = sqlite3.connect("/etc/x-ui/x-ui.db")
            rows = database.execute(
                "SELECT port, protocol, stream_settings FROM inbounds "
                "WHERE enable = 1 AND (remark LIKE 'MoonGate %' OR remark LIKE 'MoonVPN %')"
            ).fetchall()
            if not rows:
                raise RuntimeError("No managed inbound remained after the domain update")
            for port, protocol, stream_settings in rows:
                network = (json.loads(stream_settings or "{}").get("network") or "").lower()
                kind = socket.SOCK_DGRAM if protocol in ("hysteria", "wireguard") or network == "hysteria" else socket.SOCK_STREAM
                probe = socket.socket(socket.AF_INET, kind)
                probe.settimeout(2)
                try:
                    if kind == socket.SOCK_STREAM:
                        probe.connect(("127.0.0.1", int(port)))
                    else:
                        wanted = format(int(port), "04X")
                        listening = False
                        for table in ("/proc/net/udp", "/proc/net/udp6"):
                            with open(table, encoding="utf-8") as source:
                                if any(line.split()[1].endswith(":" + wanted)
                                       for line in source if ":" in line):
                                    listening = True
                                    break
                        if not listening:
                            raise RuntimeError("A managed UDP listener did not start")
                finally:
                    probe.close()
            database.close()
            PY_VERIFY
            committed=1
            trap - EXIT
            printf 'MOON_DOMAIN_VERIFIED=%s\n' "${'$'}new_domain"
        """.trimIndent()
    }
}
