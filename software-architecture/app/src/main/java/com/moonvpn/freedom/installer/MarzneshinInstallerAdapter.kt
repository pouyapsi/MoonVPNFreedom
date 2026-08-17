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
        val host64 = encode(server.host)
        val admin64 = encode(admin)
        val password64 = encode(password)
        val result = executor.executeDetailedAsRoot(server, """
            set -euo pipefail
            domain=${'$'}(printf '%s' '$domain64' | base64 -d)
            expected_ip=${'$'}(printf '%s' '$host64' | base64 -d)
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
            export MOON_TOKEN="${'$'}token" MOON_DOMAIN="${'$'}domain"
            install -d -m 700 /var/lib/moonvpn
            python3 - <<'PY_MARZNESHIN_PROVISION'
            import base64, json, os, secrets, urllib.error, urllib.request
            base = "http://127.0.0.1:8200"
            headers = {"Authorization": "Bearer " + os.environ["MOON_TOKEN"],
                       "Content-Type": "application/json"}
            def call(path, method="GET", payload=None, authenticated=True, raw=False):
                data = None if payload is None else json.dumps(payload).encode()
                request = urllib.request.Request(base + path, data=data, method=method,
                    headers=headers if authenticated else {})
                with urllib.request.urlopen(request, timeout=30) as response:
                    body = response.read()
                    return body.decode() if raw else (json.loads(body) if body else None)
            inbounds = call("/api/inbounds")["items"]
            if not inbounds:
                raise RuntimeError("Marzneshin created no local inbound")
            inbound = inbounds[0]
            hosts = call("/api/inbounds/hosts")["items"]
            if not any(item.get("inbound_id") == inbound["id"] for item in hosts):
                call("/api/inbounds/hosts", "POST", {
                    "remark": "MoonVPN ({USERNAME}) [{PROTOCOL} - {TRANSPORT}]",
                    "address": os.environ["MOON_DOMAIN"],
                    "protocol": inbound["protocol"], "inbound_id": inbound["id"],
                    "service_ids": [], "chain_ids": []
                })
            for user in call("/api/users")["items"]:
                if user["username"].startswith("moonverify_"):
                    call("/api/users/" + user["username"], "DELETE")
            for service in call("/api/services")["items"]:
                if service.get("name") == "MoonVPN seven-day verification":
                    call("/api/services/" + str(service["id"]), "DELETE")
            service = call("/api/services", "POST", {
                "name": "MoonVPN seven-day verification",
                "inbound_ids": [inbound["id"]]
            })
            username = "moonverify_" + secrets.token_hex(4)
            user = call("/api/users", "POST", {
                "username": username, "expire_strategy": "start_on_first_use",
                "usage_duration": 604800, "data_limit": 0,
                "service_ids": [service["id"]],
                "note": "Disposable MoonVPN verification user"
            })
            encoded = call("/sub/" + username + "/" + user["key"],
                           authenticated=False, raw=True)
            decoded = base64.b64decode(encoded + "===").decode(errors="replace")
            if not any(scheme in decoded for scheme in
                       ("vmess://", "vless://", "trojan://", "ss://", "hysteria2://")):
                raise RuntimeError("Generated subscription contained no usable proxy link")
            call("/api/users/" + username, "DELETE")
            try:
                call("/api/users/" + username)
                raise RuntimeError("Disposable verification user was not deleted")
            except urllib.error.HTTPError as error:
                if error.code != 404:
                    raise
            call("/api/services/" + str(service["id"]), "DELETE")
            state = {"panel": "marzneshin", "inbound_id": inbound["id"],
                     "port": json.loads(inbound["config"])["port"],
                     "protocol": inbound["protocol"], "host_configured": True,
                     "subscription_fetched": True, "test_user_deleted": True}
            with open("/var/lib/moonvpn/marzneshin-provisioning.json", "w") as output:
                json.dump(state, output)
            PY_MARZNESHIN_PROVISION
            chmod 600 /var/lib/moonvpn/marzneshin-provisioning.json
            inbound_port=${'$'}(python3 -c \
              'import json;print(json.load(open("/var/lib/moonvpn/marzneshin-provisioning.json"))["port"])')
            ss -lntH | awk '{print ${'$'}4}' | grep -Eq "(^|:)${'$'}inbound_port${'$'}"
            if command -v ufw >/dev/null 2>&1; then
              ufw allow "${'$'}inbound_port/tcp" comment 'MoonVPN Marzneshin inbound' >/dev/null
            fi
            resolved=${'$'}(getent ahostsv4 "${'$'}domain" | awk 'NR==1 {print ${'$'}1}')
            test "${'$'}resolved" = "${'$'}expected_ip" || {
              echo "Domain does not point to this server yet." >&2; exit 45;
            }
            export DEBIAN_FRONTEND=noninteractive
            command -v nginx >/dev/null || { apt-get update -qq; apt-get install -y -qq nginx; }
            command -v certbot >/dev/null || { apt-get update -qq; apt-get install -y -qq certbot; }
            cat > /etc/nginx/sites-available/moonvpn-marzneshin.conf <<NGINX_HTTP
            server {
              listen 80;
              listen [::]:80;
              server_name ${'$'}domain;
              location / { proxy_pass http://127.0.0.1:8200; proxy_set_header Host ${'$'}domain; }
            }
            NGINX_HTTP
            ln -sfn /etc/nginx/sites-available/moonvpn-marzneshin.conf \
              /etc/nginx/sites-enabled/moonvpn-marzneshin.conf
            rm -f /etc/nginx/sites-enabled/default
            nginx -t; systemctl enable --now nginx
            if [ ! -s "/etc/letsencrypt/live/${'$'}domain/fullchain.pem" ]; then
              systemctl stop nginx
              certbot certonly --standalone --non-interactive --agree-tos \
                --register-unsafely-without-email -d "${'$'}domain"
              systemctl start nginx
            fi
            cat > /etc/nginx/sites-available/moonvpn-marzneshin.conf <<NGINX_HTTPS
            server {
              listen 80;
              listen [::]:80;
              server_name ${'$'}domain;
              location / { proxy_pass http://127.0.0.1:8200; proxy_set_header Host ${'$'}domain; }
            }
            server {
              listen 443 ssl http2;
              listen [::]:443 ssl http2;
              server_name ${'$'}domain;
              ssl_certificate /etc/letsencrypt/live/${'$'}domain/fullchain.pem;
              ssl_certificate_key /etc/letsencrypt/live/${'$'}domain/privkey.pem;
              ssl_protocols TLSv1.2 TLSv1.3;
              location / {
                proxy_pass http://127.0.0.1:8200;
                proxy_set_header Host ${'$'}domain;
                proxy_set_header X-Forwarded-Proto https;
              }
            }
            NGINX_HTTPS
            nginx -t; systemctl restart nginx
            curl -fsS --max-time 20 "https://${'$'}domain/dashboard/" >/dev/null
        """.trimIndent(), 1_200)
        return PanelOperationResult(
            success = result.success,
            message = if (result.success) {
                "Marzneshin, local Marznode, HTTPS, inbound, Host Settings and the disposable seven-day verification subscription were verified."
            } else "Marzneshin installation failed.",
            details = result.error ?: result.stderr,
            panelUrl = if (result.success) "https://$domain/dashboard/" else null,
            deliveryEvidence = if (result.success) PanelDeliveryEvidence(
                inbounds = emptyList(), hostConfigured = true,
                subscriptionFetched = true, endpointReachable = true,
                testUserDeleted = true
            ) else null
        )
    }

    override suspend fun verify(server: ServerConnectionInfo): PanelOperationResult {
        val domain = server.domain?.trim()?.lowercase().orEmpty()
        val admin = server.panelUsername.orEmpty()
        val password = server.panelPassword.orEmpty()
        if (domain.isBlank() || admin.isBlank() || password.isBlank()) {
            return PanelOperationResult(false, "Domain and panel credentials are required for verification.")
        }
        val domain64 = encode(domain)
        val admin64 = encode(admin)
        val password64 = encode(password)
        val result = executor.executeDetailedAsRoot(server, """
            set -euo pipefail
            domain=${'$'}(printf '%s' '$domain64' | base64 -d)
            admin=${'$'}(printf '%s' '$admin64' | base64 -d)
            password=${'$'}(printf '%s' '$password64' | base64 -d)
            test -f /etc/opt/marzneshin/.env; test -f /var/lib/marzneshin/db.sqlite3
            test -s /var/lib/moonvpn/marzneshin-provisioning.json
            cd /etc/opt/marzneshin
            test "${'$'}(docker inspect -f '{{.State.Running}}' marzneshin-marzneshin-1)" = true
            test "${'$'}(docker inspect -f '{{.State.Running}}' marzneshin-marznode-1)" = true
            curl -fsS http://127.0.0.1:8200/dashboard/ >/dev/null
            curl -fsS --max-time 20 "https://${'$'}domain/dashboard/" >/dev/null
            token=${'$'}(curl -fsS --data-urlencode "username=${'$'}admin" \
              --data-urlencode "password=${'$'}password" \
              http://127.0.0.1:8200/api/admins/token | python3 -c \
              'import json,sys;print(json.load(sys.stdin)["access_token"])')
            export MOON_TOKEN="${'$'}token"
            python3 - <<'PY_VERIFY_MARZNESHIN'
            import json, os, urllib.request
            base = "http://127.0.0.1:8200"
            headers = {"Authorization": "Bearer " + os.environ["MOON_TOKEN"]}
            def get(path):
                return json.load(urllib.request.urlopen(
                    urllib.request.Request(base + path, headers=headers), timeout=20))
            state = json.load(open("/var/lib/moonvpn/marzneshin-provisioning.json"))
            assert state["host_configured"] and state["subscription_fetched"]
            assert state["test_user_deleted"]
            assert get("/api/inbounds")["items"]
            assert get("/api/inbounds/hosts")["items"]
            assert any(node["status"] == "healthy" for node in get("/api/nodes")["items"])
            print(state["port"])
            PY_VERIFY_MARZNESHIN
            inbound_port=${'$'}(python3 -c \
              'import json;print(json.load(open("/var/lib/moonvpn/marzneshin-provisioning.json"))["port"])')
            ss -lntH | awk '{print ${'$'}4}' | grep -Eq "(^|:)${'$'}inbound_port${'$'}"
        """.trimIndent(), 120)
        return PanelOperationResult(result.success,
            if (result.success) "Marzneshin, Marznode, HTTPS, API, inbound, Host Settings and cleanup evidence were verified."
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
