package com.moonvpn.freedom.installer

import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import java.nio.charset.StandardCharsets
import android.util.Base64

object RemnawavePreflightPolicy {
    const val MIN_MEMORY_KIB = 1_800_000L
    const val MIN_AVAILABLE_MEMORY_KIB = 900_000L
    const val MIN_DISK_KIB = 19_500_000L

    fun validate(memoryKiB: Long, availableMemoryKiB: Long, diskKiB: Long, portsFree: Boolean, existing: Boolean, cpuCores: Long? = null): String? = when {
        memoryKiB < MIN_MEMORY_KIB -> "Remnawave Panel requires a server with at least 2 GB RAM."
        cpuCores != null && cpuCores < 2 -> "Remnawave Panel requires at least 2 CPU cores."
        availableMemoryKiB < MIN_AVAILABLE_MEMORY_KIB -> "Remnawave requires at least 1 GB available RAM before installation."
        diskKiB < MIN_DISK_KIB -> "Remnawave Panel requires at least 20 GB free disk space."
        !portsFree -> "A required Remnawave port (1234, 3000, 3001, 6767 or 62052) is already in use."
        existing -> "Remnawave is already installed; use update or migration instead of overwriting it."
        else -> null
    }
}

class RemnawaveInstallerAdapter(
    private val executor: SshCommandExecutor = SshCommandExecutor()
) : PanelInstallerAdapter {
    override val panel = PanelType.REMNAWAVE

    override suspend fun createBackup(server: ServerConnectionInfo): PanelBackup {
        val result = executor.executeDetailedAsRoot(server, """
            set -eu; dir=/var/backups/moonvpn; mkdir -p "${'$'}dir"
            stamp=${'$'}(date -u +%Y%m%dT%H%M%SZ); archive="${'$'}dir/remnawave-${'$'}stamp.tar.gz"
            if [ ! -d /opt/remnawave ]; then echo NONE; exit 0; fi
            if docker inspect remnawave-db >/dev/null 2>&1; then
              docker exec remnawave-db sh -c 'pg_dump -U "${'$'}POSTGRES_USER" "${'$'}POSTGRES_DB"' \
                > /opt/remnawave/moonvpn-db-backup.sql
              chmod 600 /opt/remnawave/moonvpn-db-backup.sql
            fi
            paths="opt/remnawave"
            [ -d /opt/remnanode ] && paths="${'$'}paths opt/remnanode"
            [ -f /var/lib/moonvpn/remnawave-provisioning.json ] && \
              paths="${'$'}paths var/lib/moonvpn/remnawave-provisioning.json"
            [ -f /etc/nginx/sites-available/moonvpn-remnawave.conf ] && \
              paths="${'$'}paths etc/nginx/sites-available/moonvpn-remnawave.conf"
            tar -C / -czf "${'$'}archive" ${'$'}paths; chmod 600 "${'$'}archive"
            sha256sum "${'$'}archive" > "${'$'}archive.sha256"; echo "${'$'}archive"
        """.trimIndent(), 300)
        check(result.success) { result.error ?: result.stderr }
        val path = result.stdout.lineSequence().map(String::trim)
            .lastOrNull { it == "NONE" || it.startsWith("/var/backups/moonvpn/remnawave-") }
        return PanelBackup(path?.takeUnless { it == "NONE" })
    }

    override suspend fun install(server: ServerConnectionInfo): PanelOperationResult {
        val domain = server.domain?.trim()?.lowercase()?.takeIf(::validDomain)
            ?: return PanelOperationResult(false, "Remnawave requires a valid panel domain.")
        val username = server.panelUsername?.trim()?.takeIf(String::isNotEmpty)
            ?: return PanelOperationResult(false, "A Remnawave administrator username is required.")
        val password = server.panelPassword?.takeIf(::validAdminPassword)
            ?: return PanelOperationResult(false, "Remnawave requires a 24+ character password with uppercase, lowercase and numbers.")

        val inspection = executor.executeDetailedAsRoot(server, """
            set -eu
            memory=${'$'}(awk '/MemTotal/{print ${'$'}2}' /proc/meminfo)
            available=${'$'}(awk '/MemAvailable/{print ${'$'}2}' /proc/meminfo)
            disk=${'$'}(df -Pk / | awk 'NR==2{print ${'$'}4}')
            cores=${'$'}(getconf _NPROCESSORS_ONLN)
            ports=1; for p in 1234 3000 3001 6767 62052; do ss -lnt | grep -q ":${'$'}p " && ports=0 || true; done
            existing=0; [ -d /opt/remnawave ] && existing=1 || true
            printf 'MOON_PREFLIGHT=%s|%s|%s|%s|%s|%s\n' "${'$'}memory" "${'$'}available" "${'$'}disk" "${'$'}ports" "${'$'}existing" "${'$'}cores"
        """.trimIndent())
        if (!inspection.success) return PanelOperationResult(false, "Remnawave preflight failed.", inspection.error ?: inspection.stderr)
        val values = inspection.stdout.lineSequence().firstOrNull { it.startsWith("MOON_PREFLIGHT=") }
            ?.substringAfter('=')?.split('|')
            ?: return PanelOperationResult(false, "Remnawave preflight returned no result.")
        RemnawavePreflightPolicy.validate(values[0].toLong(), values[1].toLong(), values[2].toLong(), values[3] == "1", values[4] == "1", values[5].toLong())
            ?.let { return PanelOperationResult(false, it) }

        val result = executor.executeDetailedAsRoot(server, """
            set -euo pipefail
            domain=${'$'}(printf '%s' '${encode(domain)}' | base64 -d)
            admin=${'$'}(printf '%s' '${encode(username)}' | base64 -d)
            password=${'$'}(printf '%s' '${encode(password)}' | base64 -d)
            cert_dir="/etc/letsencrypt/live/${'$'}domain"
            test -s "${'$'}cert_dir/fullchain.pem"; test -s "${'$'}cert_dir/privkey.pem"
            command -v docker >/dev/null || curl -fsSL https://get.docker.com | sh
            command -v nginx >/dev/null
            pull_image() {
              official="${'$'}1"; mirror="${'$'}2"
              docker image inspect "${'$'}official" >/dev/null 2>&1 && return 0
              if ! timeout 120 docker pull "${'$'}official"; then
                docker pull "${'$'}mirror"
                docker tag "${'$'}mirror" "${'$'}official"
              fi
            }
            pull_image remnawave/backend:2 docker.arvancloud.ir/remnawave/backend:2
            pull_image postgres:18.4 docker.arvancloud.ir/library/postgres:18.4
            pull_image valkey/valkey:9-alpine docker.arvancloud.ir/valkey/valkey:9-alpine
            pull_image remnawave/node:latest docker.arvancloud.ir/remnawave/node:latest
            public_port=8446
            while ss -lnt | grep -q ":${'$'}public_port "; do public_port=${'$'}((public_port + 1)); done
            install -d -m 700 /opt/remnawave
            cd /opt/remnawave
            curl -fsSLo docker-compose.yml https://raw.githubusercontent.com/remnawave/backend/refs/heads/main/docker-compose-prod.yml
            curl -fsSLo .env https://raw.githubusercontent.com/remnawave/backend/refs/heads/main/.env.sample
            auth_secret=${'$'}(openssl rand -hex 64); api_secret=${'$'}(openssl rand -hex 64)
            app_secret=${'$'}(openssl rand -hex 64); db_pass=${'$'}(openssl rand -hex 24)
            metrics_pass=${'$'}(openssl rand -hex 32); webhook_secret=${'$'}(openssl rand -hex 32)
            sed -i "s/^JWT_AUTH_SECRET=.*/JWT_AUTH_SECRET=${'$'}auth_secret/" .env
            sed -i "s/^JWT_API_TOKENS_SECRET=.*/JWT_API_TOKENS_SECRET=${'$'}api_secret/" .env
            if grep -q '^APP_SECRET=' .env; then
              sed -i "s/^APP_SECRET=.*/APP_SECRET=${'$'}app_secret/" .env
            elif grep -q '^#APP_SECRET=' .env; then
              sed -i "s/^#APP_SECRET=.*/APP_SECRET=${'$'}app_secret/" .env
            else
              printf '\nAPP_SECRET=%s\n' "${'$'}app_secret" >> .env
            fi
            sed -i "s/^POSTGRES_PASSWORD=.*/POSTGRES_PASSWORD=${'$'}db_pass/" .env
            sed -i "s|^DATABASE_URL=.*|DATABASE_URL=\"postgresql://postgres:${'$'}db_pass@remnawave-db:5432/postgres\"|" .env
            sed -i "s/^METRICS_PASS=.*/METRICS_PASS=${'$'}metrics_pass/" .env
            sed -i "s/^WEBHOOK_SECRET_HEADER=.*/WEBHOOK_SECRET_HEADER=${'$'}webhook_secret/" .env
            sed -i "s/^FRONT_END_DOMAIN=.*/FRONT_END_DOMAIN=${'$'}domain:${'$'}public_port/" .env
            sed -i "s/^PANEL_DOMAIN=.*/PANEL_DOMAIN=${'$'}domain:${'$'}public_port/" .env
            sed -i "s|^SUB_PUBLIC_DOMAIN=.*|SUB_PUBLIC_DOMAIN=${'$'}domain:${'$'}public_port/api/sub|" .env
            chmod 600 .env
            docker compose up -d --pull never
            for n in ${'$'}(seq 1 120); do
              [ "${'$'}(docker inspect -f '{{.State.Health.Status}}' remnawave 2>/dev/null || true)" = healthy ] && break
              sleep 2
            done
            test "${'$'}(docker inspect -f '{{.State.Health.Status}}' remnawave)" = healthy
            cat > /etc/nginx/sites-available/moonvpn-remnawave.conf <<EOF
            server {
                listen ${'$'}public_port ssl http2;
                listen [::]:${'$'}public_port ssl http2;
                server_name ${'$'}domain;
                ssl_certificate ${'$'}cert_dir/fullchain.pem;
                ssl_certificate_key ${'$'}cert_dir/privkey.pem;
                location / {
                    proxy_http_version 1.1;
                    proxy_pass http://127.0.0.1:3000;
                    proxy_set_header Host ${'$'}host;
                    proxy_set_header X-Real-IP ${'$'}remote_addr;
                    proxy_set_header X-Forwarded-For ${'$'}proxy_add_x_forwarded_for;
                    proxy_set_header X-Forwarded-Proto https;
                }
            }
            EOF
            ln -sf /etc/nginx/sites-available/moonvpn-remnawave.conf /etc/nginx/sites-enabled/moonvpn-remnawave.conf
            nginx -t; systemctl reload nginx
            if command -v ufw >/dev/null && ufw status | grep -q '^Status: active'; then
              ufw allow "${'$'}public_port/tcp" comment 'MoonVPN Remnawave panel'
            fi
            curl -kfsS "https://127.0.0.1:${'$'}public_port/api/auth/status" -H "Host: ${'$'}domain" >/dev/null
            export MOON_REMNA_ADMIN="${'$'}admin" MOON_REMNA_PASSWORD="${'$'}password"
            export MOON_REMNA_URL="https://127.0.0.1:${'$'}public_port" MOON_REMNA_DOMAIN="${'$'}domain"
            python3 - <<'PY'
            import json, os, ssl, urllib.error, urllib.request
            login_body={"username":os.environ["MOON_REMNA_ADMIN"],"password":os.environ["MOON_REMNA_PASSWORD"]}
            def request(path, payload=None, token=None):
                headers={"Content-Type":"application/json","Host":os.environ["MOON_REMNA_DOMAIN"],
                         "X-Remnawave-Client-Type":"browser"}
                if token: headers["Authorization"]="Bearer "+token
                data=None if payload is None else json.dumps(payload).encode()
                req=urllib.request.Request(os.environ["MOON_REMNA_URL"]+path, data=data,
                    headers=headers, method="GET" if payload is None else "POST")
                with urllib.request.urlopen(req, context=ssl._create_unverified_context(), timeout=30) as response:
                    return json.load(response)
            try:
                data=request("/api/auth/register", login_body)
            except urllib.error.HTTPError as error:
                if error.code != 403: raise
                data=request("/api/auth/login", login_body)
            token=data["response"]["accessToken"]
            key_data=request("/api/keygen", token=token)
            def find_secret(value):
                if isinstance(value, dict):
                    for key, item in value.items():
                        if key.lower() in ("key", "secretkey", "secret_key") and isinstance(item, str) and len(item) >= 32:
                            return item
                    for item in value.values():
                        found=find_secret(item)
                        if found: return found
                return None
            secret=find_secret(key_data)
            assert secret, "Remnawave keygen returned no node secret"
            os.makedirs("/opt/remnanode", mode=0o700, exist_ok=True)
            with open("/opt/remnanode/.env", "w", encoding="utf-8") as output:
                output.write("NODE_PORT=62052\nSECRET_KEY="+secret+"\n")
            os.chmod("/opt/remnanode/.env", 0o600)
            with open("/opt/remnanode/docker-compose.yml", "w", encoding="utf-8") as output:
                output.write('''services:\n  remnanode:\n    container_name: remnanode\n    image: remnawave/node:latest\n    restart: always\n    network_mode: host\n    env_file:\n      - .env\n''')
            PY
            cd /opt/remnanode
            docker compose up -d --pull never
            for n in ${'$'}(seq 1 60); do ss -lnt | grep -q ':62052 ' && break; sleep 2; done
            ss -lnt | grep -q ':62052 '
            gateway=${'$'}(docker network inspect remnawave-network -f '{{(index .IPAM.Config 0).Gateway}}')
            export MOON_NODE_ADDRESS="${'$'}gateway" MOON_NODE_PORT=62052 MOON_INBOUND_PORT=1234
            install -d -m 700 /var/lib/moonvpn
            python3 - <<'PY'
            import datetime, json, os, ssl, time, urllib.request
            base=os.environ["MOON_REMNA_URL"]
            domain=os.environ["MOON_REMNA_DOMAIN"]
            headers={"Content-Type":"application/json","Host":domain,"X-Remnawave-Client-Type":"browser"}
            context=ssl._create_unverified_context()
            def call(path, payload=None, token=None):
                current=dict(headers)
                if token: current["Authorization"]="Bearer "+token
                data=None if payload is None else json.dumps(payload).encode()
                req=urllib.request.Request(base+path, data=data, headers=current,
                    method="GET" if payload is None else "POST")
                with urllib.request.urlopen(req, context=context, timeout=30) as response:
                    return json.load(response)
            login=call("/api/auth/login", {"username":os.environ["MOON_REMNA_ADMIN"],
                "password":os.environ["MOON_REMNA_PASSWORD"]})
            token=login["response"]["accessToken"]
            def objects(value):
                found=[]
                if isinstance(value, dict):
                    if isinstance(value.get("uuid"), str): found.append(value)
                    for item in value.values(): found.extend(objects(item))
                elif isinstance(value, list):
                    for item in value: found.extend(objects(item))
                return found
            profiles=objects(call("/api/config-profiles", token=token))
            profile=next(item for item in profiles if item.get("uuid"))
            inbounds=objects(call("/api/config-profiles/inbounds", token=token))
            inbound=next((item for item in inbounds if item.get("configProfileUuid")==profile["uuid"]), inbounds[0])
            squads=objects(call("/api/internal-squads", token=token))
            squad=next(item for item in squads if item.get("uuid"))
            node=call("/api/nodes", {
                "name":"Moon Local Node", "address":os.environ["MOON_NODE_ADDRESS"],
                "port":int(os.environ["MOON_NODE_PORT"]), "countryCode":"IR",
                "isTrafficTrackingActive":False,
                "configProfile":{"activeConfigProfileUuid":profile["uuid"],
                                 "activeInbounds":[inbound["uuid"]]}
            }, token)["response"]
            host=call("/api/hosts", {
                "inbound":{"configProfileUuid":profile["uuid"],
                           "configProfileInboundUuid":inbound["uuid"]},
                "remark":"Moon Shadowsocks", "address":domain,
                "port":int(os.environ["MOON_INBOUND_PORT"]), "securityLayer":"NONE",
                "isDisabled":False, "isHidden":False, "nodes":[node["uuid"]]
            }, token)["response"]
            expiry=(datetime.datetime.now(datetime.timezone.utc)+datetime.timedelta(days=7)).isoformat(timespec="milliseconds").replace("+00:00", "Z")
            user=call("/api/users", {
                "username":"moon_remna_"+str(int(time.time()))[-8:], "status":"ACTIVE",
                "trafficLimitBytes":0, "trafficLimitStrategy":"NO_RESET", "expireAt":expiry,
                "hwidDeviceLimit":0, "activeInternalSquads":[squad["uuid"]]
            }, token)["response"]
            panel_url="https://"+domain+":"+base.rsplit(":",1)[1]
            subscription=user.get("subscriptionUrl") or (panel_url+"/api/sub/"+user["shortUuid"])
            state={"panelUrl":panel_url+"/", "nodeUuid":node["uuid"], "hostUuid":host["uuid"],
                   "userUuid":user["uuid"], "username":user["username"], "expireAt":expiry,
                   "profileUuid":profile["uuid"], "inboundUuid":inbound["uuid"],
                   "squadUuid":squad["uuid"], "subscriptionUrl":subscription,
                   "inboundPort":int(os.environ["MOON_INBOUND_PORT"])}
            with open("/var/lib/moonvpn/remnawave-provisioning.json", "w", encoding="utf-8") as output:
                json.dump(state, output)
            os.chmod("/var/lib/moonvpn/remnawave-provisioning.json", 0o600)
            print("MOON_SUBSCRIPTION_URL="+subscription)
            PY
            if command -v ufw >/dev/null && ufw status | grep -q '^Status: active'; then
              ufw allow 1234/tcp comment 'MoonVPN Remnawave inbound'
              ufw allow 1234/udp comment 'MoonVPN Remnawave inbound'
            fi
            for n in ${'$'}(seq 1 60); do ss -lntup | grep -q ':1234 ' && break; sleep 2; done
            ss -lntup | grep -q ':1234 '
            printf 'MOON_PANEL_URL=https://%s:%s/\n' "${'$'}domain" "${'$'}public_port"
        """.trimIndent(), 1_800)
        val url = result.stdout.lineSequence().firstOrNull { it.startsWith("MOON_PANEL_URL=") }?.substringAfter('=')
        return PanelOperationResult(result.success,
            if (result.success) "Remnawave, PostgreSQL, Valkey, Node, Host, seven-day test user and HTTPS reverse proxy were installed."
            else "Remnawave installation or administrator registration failed.",
            result.error ?: result.stderr, url)
    }

    override suspend fun verify(server: ServerConnectionInfo): PanelOperationResult {
        val domain = server.domain?.trim()?.lowercase()?.takeIf(::validDomain)
            ?: return PanelOperationResult(false, "Remnawave verification requires the panel domain.")
        val username = server.panelUsername?.trim()?.takeIf(String::isNotEmpty)
            ?: return PanelOperationResult(false, "Remnawave verification requires the administrator username.")
        val password = server.panelPassword?.takeIf(String::isNotEmpty)
            ?: return PanelOperationResult(false, "Remnawave verification requires the administrator password.")
        val result = executor.executeDetailedAsRoot(server, """
            set -euo pipefail; cd /opt/remnawave
            test "${'$'}(docker inspect -f '{{.State.Health.Status}}' remnawave)" = healthy
            test "${'$'}(docker inspect -f '{{.State.Health.Status}}' remnawave-db)" = healthy
            test "${'$'}(docker inspect -f '{{.State.Health.Status}}' remnawave-redis)" = healthy
            test "${'$'}(docker inspect -f '{{.State.Running}}' remnanode)" = true
            ss -lnt | grep -q ':62052 '
            ss -lntup | grep -q ':1234 '
            nginx -t
            export MOON_REMNA_ADMIN=${encode(username)} MOON_REMNA_PASSWORD=${encode(password)}
            export MOON_REMNA_DOMAIN=${encode(domain)}
            python3 - <<'PY'
            import base64, json, os, ssl, urllib.request
            admin=base64.b64decode(os.environ["MOON_REMNA_ADMIN"]).decode()
            password=base64.b64decode(os.environ["MOON_REMNA_PASSWORD"]).decode()
            domain=base64.b64decode(os.environ["MOON_REMNA_DOMAIN"]).decode()
            with open("/var/lib/moonvpn/remnawave-provisioning.json", encoding="utf-8") as source:
                state=json.load(source)
            base=state["panelUrl"].rstrip("/")
            context=ssl._create_unverified_context()
            headers={"Content-Type":"application/json", "X-Remnawave-Client-Type":"browser"}
            def call(path, payload=None, token=None):
                current=dict(headers)
                if token: current["Authorization"]="Bearer "+token
                data=None if payload is None else json.dumps(payload).encode()
                request=urllib.request.Request(base+path, data=data, headers=current,
                    method="GET" if payload is None else "POST")
                with urllib.request.urlopen(request, context=context, timeout=30) as response:
                    return json.load(response)
            token=call("/api/auth/login", {"username":admin,"password":password})["response"]["accessToken"]
            def all_objects(value):
                result=[]
                if isinstance(value, dict):
                    result.append(value)
                    for item in value.values(): result.extend(all_objects(item))
                elif isinstance(value, list):
                    for item in value: result.extend(all_objects(item))
                return result
            nodes=all_objects(call("/api/nodes", token=token))
            node=next(item for item in nodes if item.get("uuid")==state["nodeUuid"])
            assert node.get("isConnected") is True
            assert any(item.get("uuid")==state["hostUuid"] for item in all_objects(call("/api/hosts", token=token)))
            assert any(item.get("uuid")==state["userUuid"] for item in all_objects(call("/api/users", token=token)))
            request=urllib.request.Request(state["subscriptionUrl"], headers={"User-Agent":"v2rayNG"})
            with urllib.request.urlopen(request, context=context, timeout=30) as response:
                subscription=response.read()
                assert response.status == 200 and subscription
            try: decoded=base64.b64decode(subscription+b"===")
            except Exception: decoded=subscription
            assert domain.encode() in decoded or domain.encode() in subscription
            PY
        """.trimIndent(), 180)
        return PanelOperationResult(result.success,
            if (result.success) "Remnawave panel, Node, Host, test user, inbound and subscription were verified."
            else "Remnawave verification failed.", result.error ?: result.stderr)
    }

    override suspend fun rollback(server: ServerConnectionInfo, backup: PanelBackup): PanelOperationResult {
        val archive = backup.remoteArchive ?: return PanelOperationResult(false,
            "No prior Remnawave backup exists; automatic removal of Docker data was skipped.")
        if (!archive.matches(Regex("^/var/backups/moonvpn/remnawave-[0-9]{8}T[0-9]{6}Z\\.tar\\.gz${'$'}")))
            return PanelOperationResult(false, "Backup path failed validation.")
        val result = executor.executeDetailedAsRoot(server, """
            set -eu; sha256sum -c "$archive.sha256"
            cd /opt/remnanode 2>/dev/null && docker compose down || true
            cd /opt/remnawave 2>/dev/null && docker compose down || true
            tar -C / -xzf "$archive"
            [ ! -f /opt/remnanode/docker-compose.yml ] || (cd /opt/remnanode && docker compose up -d --pull never)
            cd /opt/remnawave; docker compose up -d --pull never
            nginx -t && systemctl reload nginx
        """.trimIndent(), 600)
        return PanelOperationResult(result.success,
            if (result.success) "The previous Remnawave state was restored." else "Remnawave rollback failed.",
            result.error ?: result.stderr)
    }

    internal fun validAdminPassword(value: String): Boolean = value.length >= 24 &&
        value.any(Char::isUpperCase) && value.any(Char::isLowerCase) && value.any(Char::isDigit)

    private fun validDomain(value: String): Boolean = value.matches(
        Regex("^([a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,63}${'$'}")
    )

    private fun encode(value: String): String = Base64.encodeToString(
        value.toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP
    )
}
