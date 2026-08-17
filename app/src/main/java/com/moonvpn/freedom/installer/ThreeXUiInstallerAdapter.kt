package com.moonvpn.freedom.installer

import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import java.nio.charset.StandardCharsets
import android.util.Base64

object ThreeXUiPreflightPolicy {
    const val MIN_MEMORY_KIB = 450_000L
    const val MIN_DISK_KIB = 1_500_000L
    private val supported = setOf("ubuntu", "debian", "armbian", "almalinux", "rocky", "fedora")

    fun validate(os: String, memoryKiB: Long, diskKiB: Long, existingXUi: Boolean): String? = when {
        os.lowercase() !in supported -> "3x-ui is not supported on this server operating system."
        memoryKiB < MIN_MEMORY_KIB -> "3x-ui requires at least 512 MB RAM."
        diskKiB < MIN_DISK_KIB -> "3x-ui requires at least 1.5 GB free disk space."
        existingXUi -> "An x-ui based panel is already installed; it must be migrated or removed first."
        else -> null
    }
}

class ThreeXUiInstallerAdapter(
    private val executor: SshCommandExecutor = SshCommandExecutor()
) : PanelInstallerAdapter {
    override val panel = PanelType.THREE_X_UI

    override suspend fun createBackup(server: ServerConnectionInfo): PanelBackup {
        val result = executor.executeDetailedAsRoot(server, """
            set -eu
            dir=/var/backups/moonvpn; mkdir -p "${'$'}dir"; stamp=${'$'}(date -u +%Y%m%dT%H%M%SZ)
            archive="${'$'}dir/3x-ui-${'$'}stamp.tar.gz"; paths=""
            if [ -d /etc/x-ui ]; then paths="${'$'}paths etc/x-ui"; fi
            if [ -d /usr/local/x-ui ]; then paths="${'$'}paths usr/local/x-ui"; fi
            if [ -f /etc/default/x-ui ]; then paths="${'$'}paths etc/default/x-ui"; fi
            if [ -f /etc/systemd/system/x-ui.service ]; then paths="${'$'}paths etc/systemd/system/x-ui.service"; fi
            if [ -z "${'$'}paths" ]; then echo NONE; else
              tar -C / -czf "${'$'}archive" ${'$'}paths; chmod 600 "${'$'}archive"
              sha256sum "${'$'}archive" > "${'$'}archive.sha256"; echo "${'$'}archive"
            fi
        """.trimIndent(), 300)
        check(result.success) {
            listOfNotNull(result.error, result.stderr.ifBlank { null }, result.stdout.ifBlank { null })
                .joinToString("\n")
                .ifBlank { "Could not create the 3x-ui backup." }
        }
        val path = result.stdout.lineSequence().map(String::trim)
            .lastOrNull { it == "NONE" || it.startsWith("/var/backups/moonvpn/3x-ui-") }
        return PanelBackup(path?.takeUnless { it == "NONE" })
    }

    override suspend fun install(server: ServerConnectionInfo): PanelOperationResult {
        val domain = server.domain?.trim()?.lowercase()?.takeIf(String::isNotEmpty)
            ?: return PanelOperationResult(false, "3x-ui requires a domain so TLS and client hosts can be configured.")
        val username = server.panelUsername?.trim()?.takeIf(String::isNotEmpty)
            ?: return PanelOperationResult(false, "A panel username is required.")
        val password = server.panelPassword?.takeIf { it.length >= 10 }
            ?: return PanelOperationResult(false, "3x-ui requires a panel password of at least 10 characters.")

        val inspection = executor.executeDetailedAsRoot(server, """
            set -eu; . /etc/os-release
            memory=${'$'}(awk '/MemTotal/{print ${'$'}2}' /proc/meminfo)
            disk=${'$'}(df -Pk / | awk 'NR==2{print ${'$'}4}')
            existing=0
            { [ -e /etc/x-ui/x-ui.db ] || [ -e /usr/local/x-ui/x-ui ]; } && existing=1 || true
            printf 'MOON_PREFLIGHT=%s|%s|%s|%s\n' "${'$'}ID" "${'$'}memory" "${'$'}disk" "${'$'}existing"
        """.trimIndent())
        if (!inspection.success) return PanelOperationResult(false, "3x-ui preflight failed.", inspection.error ?: inspection.stderr)
        val values = inspection.stdout.lineSequence().firstOrNull { it.startsWith("MOON_PREFLIGHT=") }
            ?.substringAfter('=')?.split('|')
            ?: return PanelOperationResult(false, "3x-ui preflight returned no result.")
        val reason = ThreeXUiPreflightPolicy.validate(values[0], values[1].toLong(), values[2].toLong(), values[3] == "1")
        if (reason != null) return PanelOperationResult(false, reason)

        val user64 = encode(username)
        val pass64 = encode(password)
        val host64 = encode(domain)
        val email64 = encode(server.email?.trim()?.takeIf { it.contains("@") } ?: "admin@$domain")
        val result = executor.executeDetailedAsRoot(server, """
            set -euo pipefail
            username=${'$'}(printf '%s' '$user64' | base64 -d)
            password=${'$'}(printf '%s' '$pass64' | base64 -d)
            public_host=${'$'}(printf '%s' '$host64' | base64 -d)
            acme_email=${'$'}(printf '%s' '$email64' | base64 -d)
            panel_port=${'$'}(python3 - <<'PY'
            import socket
            s=socket.socket(); s.bind(('',0)); print(s.getsockname()[1]); s.close()
            PY
            )
            web_path="moon3x-${'$'}(openssl rand -hex 12)"
            install -d -m 700 /var/lib/moonvpn
            touch /var/lib/moonvpn/3x-ui-new-install
            curl -fsSL https://raw.githubusercontent.com/MHSanaei/3x-ui/master/install.sh -o /tmp/moon-3x-ui.sh
            chmod 700 /tmp/moon-3x-ui.sh
            XUI_NONINTERACTIVE=1 XUI_USERNAME="${'$'}username" XUI_PASSWORD="${'$'}password" \
              XUI_PANEL_PORT="${'$'}panel_port" XUI_WEB_BASE_PATH="${'$'}web_path" \
              XUI_SSL_MODE=none XUI_ENABLE_FAIL2BAN=false \
              timeout 1200 bash /tmp/moon-3x-ui.sh > /var/log/moonvpn-3x-ui-install.log 2>&1
            rm -f /tmp/moon-3x-ui.sh
            . /etc/x-ui/install-result.env
            test "${'$'}XUI_USERNAME" = "${'$'}username"
            test "${'$'}XUI_PANEL_PORT" = "${'$'}panel_port"
            systemctl is-active --quiet x-ui
            scheme=http
            cert_dir="/root/cert/${'$'}public_host"
            if [ -s "${'$'}cert_dir/fullchain.pem" ] && [ -s "${'$'}cert_dir/privkey.pem" ]; then
              /usr/local/x-ui/x-ui cert -webCert "${'$'}cert_dir/fullchain.pem" \
                -webCertKey "${'$'}cert_dir/privkey.pem"
              systemctl restart x-ui; scheme=https
              for n in ${'$'}(seq 1 30); do
                curl -kfsS "https://127.0.0.1:${'$'}panel_port/${'$'}web_path/" >/dev/null 2>&1 && break
                sleep 1
              done
              curl -kfsS "https://127.0.0.1:${'$'}panel_port/${'$'}web_path/" >/dev/null
            else
              missing_packages=""
              command -v socat >/dev/null 2>&1 || missing_packages="${'$'}missing_packages socat"
              command -v openssl >/dev/null 2>&1 || missing_packages="${'$'}missing_packages openssl"
              command -v curl >/dev/null 2>&1 || missing_packages="${'$'}missing_packages curl"
              command -v cron >/dev/null 2>&1 || command -v crond >/dev/null 2>&1 || missing_packages="${'$'}missing_packages cron"
              if [ -n "${'$'}missing_packages" ]; then
                apt-get -o Acquire::Retries=3 -o Acquire::http::Timeout=30 update
                DEBIAN_FRONTEND=noninteractive apt-get \
                  -o Acquire::Retries=3 -o Acquire::http::Timeout=30 \
                  install -y ${'$'}missing_packages
              fi
              if ss -lnt 2>/dev/null | awk '{print ${'$'}4}' | grep -Eq '(^|:)80${'$'}'; then
                echo "Port 80 is busy; 3x-ui cannot issue the domain certificate." >&2
                exit 70
              fi
              if [ ! -x /root/.acme.sh/acme.sh ]; then
                curl -fsSL https://get.acme.sh | sh -s email="${'$'}acme_email"
              fi
              /root/.acme.sh/acme.sh --set-default-ca --server letsencrypt
              mkdir -p "${'$'}cert_dir"
              set +e
              /root/.acme.sh/acme.sh --issue --server letsencrypt --keylength ec-256 \
                --standalone -d "${'$'}public_host"
              issue_status=${'$'}?
              set -e
              acme_fullchain="/root/.acme.sh/${'$'}{public_host}_ecc/fullchain.cer"
              acme_key="/root/.acme.sh/${'$'}{public_host}_ecc/${'$'}public_host.key"
              if [ "${'$'}issue_status" -ne 0 ] && { [ ! -s "${'$'}acme_fullchain" ] || [ ! -s "${'$'}acme_key" ]; }; then
                echo "3x-ui ACME certificate issuance failed and no reusable certificate exists." >&2
                exit "${'$'}issue_status"
              fi
              /root/.acme.sh/acme.sh --install-cert --ecc -d "${'$'}public_host" \
                --fullchain-file "${'$'}cert_dir/fullchain.pem" \
                --key-file "${'$'}cert_dir/privkey.pem" \
                --reloadcmd "systemctl restart x-ui"
              test -s "${'$'}cert_dir/fullchain.pem"
              test -s "${'$'}cert_dir/privkey.pem"
              chmod 600 "${'$'}cert_dir/privkey.pem"
              /usr/local/x-ui/x-ui cert -webCert "${'$'}cert_dir/fullchain.pem" \
                -webCertKey "${'$'}cert_dir/privkey.pem"
              systemctl restart x-ui
              scheme=https
              for n in ${'$'}(seq 1 45); do
                curl -kfsS "https://127.0.0.1:${'$'}panel_port/${'$'}web_path/" >/dev/null 2>&1 && break
                sleep 2
              done
              curl -kfsS "https://127.0.0.1:${'$'}panel_port/${'$'}web_path/" >/dev/null
            fi
            export MOON_XUI_BASE="https://127.0.0.1:${'$'}panel_port/${'$'}web_path"
            export MOON_XUI_TOKEN="${'$'}XUI_API_TOKEN" MOON_XUI_DOMAIN="${'$'}public_host"
            python3 - <<'PY'
            import json, os, socket, ssl, time, urllib.request
            base=os.environ["MOON_XUI_BASE"].rstrip("/")
            token=os.environ["MOON_XUI_TOKEN"]
            domain=os.environ["MOON_XUI_DOMAIN"]
            context=ssl._create_unverified_context()
            def api(path, data=None):
                body=None if data is None else json.dumps(data,separators=(",", ":")).encode()
                request=urllib.request.Request(base+path, data=body,
                    headers={"Authorization":"Bearer "+token,"Content-Type":"application/json"},
                    method="POST" if body is not None else "GET")
                with urllib.request.urlopen(request, context=context, timeout=40) as response:
                    result=json.load(response)
                if result.get("success") is False:
                    raise RuntimeError(result.get("msg") or path+" failed")
                return result
            if api("/panel/api/inbounds/list").get("obj"):
                raise RuntimeError("Refusing to overwrite existing 3x-ui inbounds")
            while True:
                sock=socket.socket(); sock.bind(("",0)); inbound_port=sock.getsockname()[1]; sock.close()
                if 10000 <= inbound_port <= 60000: break
            certificate="/etc/letsencrypt/live/"+domain+"/fullchain.pem"
            key="/etc/letsencrypt/live/"+domain+"/privkey.pem"
            inbound={
                "enable":True,"remark":"Moon VLESS TLS","listen":"","port":inbound_port,
                "protocol":"vless","expiryTime":0,"total":0,
                "settings":{"clients":[],"decryption":"none","fallbacks":[]},
                "streamSettings":{"network":"tcp","security":"tls",
                    "tcpSettings":{"acceptProxyProtocol":False,"header":{"type":"none"}},
                    "tlsSettings":{"serverName":domain,"minVersion":"1.2","maxVersion":"1.3",
                        "rejectUnknownSni":False,"disableSystemRoot":False,"enableSessionResumption":True,
                        "certificates":[{"certificateFile":certificate,"keyFile":key,
                            "ocspStapling":3600,"usage":"encipherment"}] }},
                "sniffing":{"enabled":True,"destOverride":["http","tls","quic"],
                    "metadataOnly":False,"routeOnly":False}}
            created=api("/panel/api/inbounds/add",inbound).get("obj") or {}
            inbound_id=created.get("id")
            if not inbound_id:
                inbound_id=next((row["id"] for row in api("/panel/api/inbounds/list").get("obj",[])
                    if row.get("remark")=="Moon VLESS TLS"),None)
            if not inbound_id: raise RuntimeError("3x-ui did not return the inbound id")
            api("/panel/api/hosts/add",{"inboundIds":[inbound_id],"remark":"Moon Direct TLS",
                "hosts":[domain],"port":inbound_port,"security":"tls","sni":domain,
                "hostHeader":domain,"tags":["MoonVPN"]})
            api("/panel/api/clients/add",{"client":{"email":"moon_test_7d","totalGB":0,
                "expiryTime":int((time.time()+7*86400)*1000),"tgId":0,"limitIp":0,"enable":True},
                "inboundIds":[inbound_id]})
            links=api("/panel/api/inbounds/allLinks").get("obj") or []
            if not links or any("@localhost:" in link for link in links):
                raise RuntimeError("3x-ui generated an invalid client host")
            os.makedirs("/var/lib/moonvpn",exist_ok=True)
            with open("/var/lib/moonvpn/3x-ui-test-links.json","w") as output:
                json.dump(links,output)
            os.chmod("/var/lib/moonvpn/3x-ui-test-links.json",0o600)
            with open("/var/lib/moonvpn/3x-ui-inbound-port","w") as output:
                output.write(str(inbound_port))
            os.chmod("/var/lib/moonvpn/3x-ui-inbound-port",0o600)
            PY
            inbound_port=${'$'}(cat /var/lib/moonvpn/3x-ui-inbound-port)
            for n in ${'$'}(seq 1 30); do
              ss -lnt | grep -q ":${'$'}inbound_port " && break
              sleep 1
            done
            ss -lnt | grep -q ":${'$'}inbound_port "
            if command -v ufw >/dev/null && ufw status | grep -q '^Status: active'; then
              ufw allow "${'$'}panel_port/tcp" comment 'MoonVPN 3x-ui panel'
              ufw allow "${'$'}inbound_port/tcp" comment 'MoonVPN 3x-ui VLESS TLS'
            fi
            printf 'MOON_PANEL_URL=%s://%s:%s/%s/\n' "${'$'}scheme" "${'$'}public_host" "${'$'}panel_port" "${'$'}web_path"
        """.trimIndent(), 1_260)
        val url = result.stdout.lineSequence().firstOrNull { it.startsWith("MOON_PANEL_URL=") }?.substringAfter('=')
        return PanelOperationResult(
            result.success,
            if (result.success) "3x-ui was installed with the requested administrator and a protected random path."
            else "3x-ui installation or verification failed.",
            result.error ?: result.stderr,
            url
        )
    }

    override suspend fun verify(server: ServerConnectionInfo): PanelOperationResult {
        val result = executor.executeDetailedAsRoot(server, """
            set -euo pipefail
            test -x /usr/local/x-ui/x-ui; test -s /etc/x-ui/x-ui.db
            test -s /etc/x-ui/install-result.env; . /etc/x-ui/install-result.env
            systemctl is-enabled --quiet x-ui; systemctl is-active --quiet x-ui
            test -n "${'$'}XUI_API_TOKEN"; test -n "${'$'}XUI_WEB_BASE_PATH"
            cert=${'$'}(/usr/local/x-ui/x-ui setting -getCert true | awk -F': ' '/cert:/{print ${'$'}2}' | tr -d '[:space:]')
            if [ -n "${'$'}cert" ]; then
              curl -kfsS "https://127.0.0.1:${'$'}XUI_PANEL_PORT/${'$'}XUI_WEB_BASE_PATH/" >/dev/null
            else
              curl -fsS "http://127.0.0.1:${'$'}XUI_PANEL_PORT/${'$'}XUI_WEB_BASE_PATH/" >/dev/null
            fi
            ss -lnt | grep -q ":${'$'}XUI_PANEL_PORT "
            test -s /var/lib/moonvpn/3x-ui-test-links.json
            inbound_port=${'$'}(cat /var/lib/moonvpn/3x-ui-inbound-port)
            ss -lnt | grep -q ":${'$'}inbound_port "
            export MOON_VERIFY_BASE="https://127.0.0.1:${'$'}XUI_PANEL_PORT/${'$'}XUI_WEB_BASE_PATH"
            export MOON_VERIFY_TOKEN="${'$'}XUI_API_TOKEN"
            python3 - <<'PY'
            import json, os, ssl, urllib.request
            def get(path):
                request=urllib.request.Request(os.environ["MOON_VERIFY_BASE"].rstrip("/")+path,
                    headers={"Authorization":"Bearer "+os.environ["MOON_VERIFY_TOKEN"]})
                with urllib.request.urlopen(request,context=ssl._create_unverified_context(),timeout=30) as r:
                    return json.load(r).get("obj") or []
            inbounds=get("/panel/api/inbounds/list")
            assert len(inbounds) >= 1
            assert len(get("/panel/api/hosts/byInbound/"+str(inbounds[0]["id"]))) >= 1
            settings=inbounds[0]["settings"]
            if isinstance(settings,str): settings=json.loads(settings)
            assert any(client.get("email")=="moon_test_7d" and client.get("limitIp",0)==0
                for client in settings.get("clients",[]))
            links=get("/panel/api/inbounds/allLinks")
            assert links and all("@localhost:" not in link for link in links)
            PY
        """.trimIndent(), 120)
        return PanelOperationResult(result.success,
            if (result.success) "3x-ui service, database, API token and local panel response were verified."
            else "3x-ui verification failed.", result.error ?: result.stderr)
    }

    override suspend fun rollback(server: ServerConnectionInfo, backup: PanelBackup): PanelOperationResult {
        val archive = backup.remoteArchive
        if (archive == null) {
            val result = executor.executeDetailedAsRoot(server, """
                set -eu
                test -f /var/lib/moonvpn/3x-ui-new-install || exit 0
                systemctl disable --now x-ui 2>/dev/null || true
                rm -rf -- /etc/x-ui /usr/local/x-ui
                rm -f -- /usr/bin/x-ui /etc/default/x-ui /etc/systemd/system/x-ui.service
                rm -f -- /var/lib/moonvpn/3x-ui-new-install
                systemctl daemon-reload
            """.trimIndent(), 180)
            return PanelOperationResult(result.success,
                if (result.success) "The incomplete new 3x-ui installation was removed." else "3x-ui cleanup failed.",
                result.error ?: result.stderr)
        }
        if (!archive.matches(Regex("^/var/backups/moonvpn/3x-ui-[0-9]{8}T[0-9]{6}Z\\.tar\\.gz${'$'}")))
            return PanelOperationResult(false, "Backup path failed validation.")
        val result = executor.executeDetailedAsRoot(server, """
            set -eu; sha256sum -c "$archive.sha256"
            systemctl stop x-ui 2>/dev/null || true
            tar -C / -xzf "$archive"; systemctl daemon-reload
            systemctl enable --now x-ui
        """.trimIndent(), 300)
        return PanelOperationResult(result.success,
            if (result.success) "The previous 3x-ui installation was restored." else "3x-ui rollback failed.",
            result.error ?: result.stderr)
    }

    private fun encode(value: String): String = Base64.encodeToString(
        value.toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP
    )
}
