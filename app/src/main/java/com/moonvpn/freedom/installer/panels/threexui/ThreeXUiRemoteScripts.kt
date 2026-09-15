package com.moonvpn.freedom.installer.panels.threexui

internal data class ThreeXUiInspection(
    val os: String,
    val memoryKiB: Long,
    val diskKiB: Long,
    val existingXUi: Boolean,
    val ownedByMoonVpn: Boolean
) {
    companion object {
        fun parse(output: String): ThreeXUiInspection? {
            val values = output.lineSequence()
                .firstOrNull { it.startsWith("MOON_PREFLIGHT=") }
                ?.substringAfter('=')
                ?.split('|')
                ?.takeIf { it.size == 5 }
                ?: return null
            return ThreeXUiInspection(
                os = values[0],
                memoryKiB = values[1].toLongOrNull() ?: return null,
                diskKiB = values[2].toLongOrNull() ?: return null,
                existingXUi = values[3] == "1",
                ownedByMoonVpn = values[4] == "1"
            )
        }
    }
}

internal object ThreeXUiRemoteScripts {
    const val INSTALL_LOG = "/var/log/moonvpn-3x-ui-install.log"
    const val OWNERSHIP_MARKER = "/var/lib/moonvpn/3x-ui-new-install"

    val createBackup = """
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
    """.trimIndent()

    val inspect = """
        set -eu; . /etc/os-release
        memory=${'$'}(awk '/MemTotal/{print ${'$'}2}' /proc/meminfo)
        disk=${'$'}(df -Pk / | awk 'NR==2{print ${'$'}4}')
        existing=0; owned=0
        { [ -e /etc/x-ui/x-ui.db ] || [ -x /usr/local/x-ui/x-ui ]; } && existing=1 || true
        if [ "${'$'}existing" -eq 1 ] && [ -f $OWNERSHIP_MARKER ]; then owned=1; fi
        printf 'MOON_PREFLIGHT=%s|%s|%s|%s|%s\n' "${'$'}ID" "${'$'}memory" "${'$'}disk" \
          "${'$'}existing" "${'$'}owned"
    """.trimIndent()

    fun install(
        user64: String,
        pass64: String,
        host64: String,
        email64: String,
        spec64: String = "",
        mainAddress64: String = "",
        relayEnabled: Boolean = false
    ): String = """
        set -euo pipefail
        username=${'$'}(printf '%s' '$user64' | base64 -d)
        password=${'$'}(printf '%s' '$pass64' | base64 -d)
        public_host=${'$'}(printf '%s' '$host64' | base64 -d)
        acme_email=${'$'}(printf '%s' '$email64' | base64 -d)
        log=$INSTALL_LOG
        marker=$OWNERSHIP_MARKER
        install -d -m 700 /var/lib/moonvpn

        existing=0
        { [ -s /etc/x-ui/x-ui.db ] || [ -x /usr/local/x-ui/x-ui ]; } && existing=1 || true
        if [ "${'$'}existing" -eq 1 ] && [ ! -f "${'$'}marker" ]; then
          echo 'An unmanaged x-ui installation was detected; MoonVPN will not overwrite it.' >&2
          exit 65
        fi
        touch "${'$'}marker"

        base_ready=0
        if [ -x /usr/local/x-ui/x-ui ] && [ -s /etc/x-ui/x-ui.db ] && \
           [ -s /etc/x-ui/install-result.env ]; then
          set +u
          . /etc/x-ui/install-result.env
          set -u
          cert=${'$'}(/usr/local/x-ui/x-ui setting -getCert true 2>/dev/null | \
            awk -F': ' '/cert:/{print ${'$'}2}' | tr -d '[:space:]')
          key=${'$'}(/usr/local/x-ui/x-ui setting -getCert true 2>/dev/null | \
            awk -F': ' '/key:/{print ${'$'}2}' | tr -d '[:space:]')
          if [ "${'$'}{XUI_USERNAME:-}" = "${'$'}username" ] && \
             [ "${'$'}{XUI_PASSWORD:-}" = "${'$'}password" ] && \
             [ -n "${'$'}{XUI_PANEL_PORT:-}" ] && [ -n "${'$'}{XUI_WEB_BASE_PATH:-}" ] && \
             [ -n "${'$'}{XUI_API_TOKEN:-}" ] && [ -s "${'$'}cert" ] && [ -s "${'$'}key" ]; then
            base_ready=1
          fi
        fi

        if [ "${'$'}base_ready" -ne 1 ]; then
          if [ "${'$'}existing" -eq 1 ] && \
             { [ ! -x /usr/local/x-ui/x-ui ] || [ ! -s /etc/x-ui/x-ui.db ]; }; then
            systemctl disable --now x-ui 2>/dev/null || true
            rm -rf -- /etc/x-ui /usr/local/x-ui
            rm -f -- /usr/bin/x-ui /etc/default/x-ui /etc/systemd/system/x-ui.service
            systemctl daemon-reload
          fi

          panel_port=${'$'}(python3 - <<'PY_PORT'
        import socket
        sock=socket.socket(); sock.bind(("",0)); print(sock.getsockname()[1]); sock.close()
        PY_PORT
          )
          web_path="moon3x-${'$'}(openssl rand -hex 12)"
          curl -fsSL https://raw.githubusercontent.com/MHSanaei/3x-ui/main/install.sh \
            -o /tmp/moon-3x-ui.sh
          chmod 700 /tmp/moon-3x-ui.sh
          set +e
          XUI_NONINTERACTIVE=1 XUI_USERNAME="${'$'}username" XUI_PASSWORD="${'$'}password" \
            XUI_PANEL_PORT="${'$'}panel_port" XUI_WEB_BASE_PATH="${'$'}web_path" \
            XUI_SSL_MODE=domain XUI_DOMAIN="${'$'}public_host" XUI_ACME_EMAIL="${'$'}acme_email" \
            XUI_ENABLE_FAIL2BAN=false \
            timeout 1200 bash /tmp/moon-3x-ui.sh >"${'$'}log" 2>&1
          status=${'$'}?
          set -e
          rm -f /tmp/moon-3x-ui.sh
          if [ "${'$'}status" -ne 0 ]; then
            tail -n 160 "${'$'}log" >&2 || true
            exit "${'$'}status"
          fi
        fi

        test -x /usr/local/x-ui/x-ui
        test -s /etc/x-ui/x-ui.db
        test -s /etc/x-ui/install-result.env
        set +u
        . /etc/x-ui/install-result.env
        set -u
        test "${'$'}{XUI_USERNAME:-}" = "${'$'}username"
        test "${'$'}{XUI_PASSWORD:-}" = "${'$'}password"
        panel_port="${'$'}XUI_PANEL_PORT"
        web_path="${'$'}{XUI_WEB_BASE_PATH#/}"
        web_path="${'$'}{web_path%/}"
        token="${'$'}{XUI_API_TOKEN:-}"
        test -n "${'$'}panel_port"; test -n "${'$'}web_path"; test -n "${'$'}token"
        printf '%s\n' "${'$'}public_host" > /var/lib/moonvpn/3x-ui-domain
        chmod 600 /var/lib/moonvpn/3x-ui-domain
        systemctl enable --now x-ui

        cert=${'$'}(/usr/local/x-ui/x-ui setting -getCert true | \
          awk -F': ' '/cert:/{print ${'$'}2}' | tr -d '[:space:]')
        key=${'$'}(/usr/local/x-ui/x-ui setting -getCert true | \
          awk -F': ' '/key:/{print ${'$'}2}' | tr -d '[:space:]')
        test -s "${'$'}cert"; test -s "${'$'}key"
        for n in ${'$'}(seq 1 60); do
          curl -kfsS "https://127.0.0.1:${'$'}panel_port/${'$'}web_path/" >/dev/null 2>&1 && break
          sleep 2
        done
        curl -kfsS "https://127.0.0.1:${'$'}panel_port/${'$'}web_path/" >/dev/null

        if [ -n '$spec64' ]; then
          main_address=${'$'}(printf '%s' '$mainAddress64' | base64 -d)
          test -n "${'$'}main_address"
          export MOON_XUI_BASE="https://127.0.0.1:${'$'}panel_port/${'$'}web_path"
          export MOON_XUI_TOKEN="${'$'}token" MOON_XUI_DOMAIN="${'$'}public_host"
          export MOON_XUI_MAIN_ADDRESS="${'$'}main_address"
          export MOON_XUI_RELAY_ENABLED="${if (relayEnabled) "1" else "0"}"
          export MOON_XUI_CERT="${'$'}cert" MOON_XUI_KEY="${'$'}key"
          export MOON_XUI_SPEC64='$spec64' MOON_XUI_ACTION=provision
          python3 - <<'PY_SELECTED_PROVISION'
${ThreeXUiProvisioningPython.script.prependIndent("        ")}
        PY_SELECTED_PROVISION
          printf 'MOON_PANEL_URL=https://%s:%s/%s/\n' \
            "${'$'}public_host" "${'$'}panel_port" "${'$'}web_path"
          exit 0
        fi

        export MOON_XUI_BASE="https://127.0.0.1:${'$'}panel_port/${'$'}web_path"
        export MOON_XUI_TOKEN="${'$'}token" MOON_XUI_DOMAIN="${'$'}public_host"
        export MOON_XUI_CERT="${'$'}cert" MOON_XUI_KEY="${'$'}key"
        python3 - <<'PY_PROVISION'
        import json, os, socket, ssl, time, urllib.parse, urllib.request
        base=os.environ["MOON_XUI_BASE"].rstrip("/")
        token=os.environ["MOON_XUI_TOKEN"]
        domain=os.environ["MOON_XUI_DOMAIN"]
        certificate=os.environ["MOON_XUI_CERT"]
        key=os.environ["MOON_XUI_KEY"]
        context=ssl._create_unverified_context()
        def api(path, data=None, method=None):
            body=None if data is None else json.dumps(data,separators=(",", ":")).encode()
            request=urllib.request.Request(base+path, data=body,
                headers={"Authorization":"Bearer "+token,"Content-Type":"application/json"},
                method=method or ("POST" if body is not None else "GET"))
            with urllib.request.urlopen(request, context=context, timeout=40) as response:
                result=json.load(response)
            if result.get("success") is False:
                raise RuntimeError(result.get("msg") or path+" failed")
            return result
        rows=api("/panel/api/inbounds/list").get("obj") or []
        moon=next((row for row in rows if row.get("remark")=="Moon VLESS TLS"),None)
        if moon is None and rows:
            raise RuntimeError("Refusing to overwrite non-MoonVPN 3x-ui inbounds")
        if moon is None:
            while True:
                sock=socket.socket(); sock.bind(("",0)); inbound_port=sock.getsockname()[1]; sock.close()
                if 10000 <= inbound_port <= 60000: break
            inbound={
                "enable":True,"remark":"Moon VLESS TLS","listen":"","port":inbound_port,
                "protocol":"vless","expiryTime":0,"total":0,
                "settings":{"clients":[],"decryption":"none","fallbacks":[]},
                "streamSettings":{"network":"tcp","security":"tls",
                    "tcpSettings":{"acceptProxyProtocol":False,"header":{"type":"none"}},
                    "tlsSettings":{"serverName":domain,"minVersion":"1.2","maxVersion":"1.3",
                        "rejectUnknownSni":False,"disableSystemRoot":False,"enableSessionResumption":True,
                        "certificates":[{"certificateFile":certificate,"keyFile":key,
                            "ocspStapling":3600,"usage":"encipherment"}]}},
                "sniffing":{"enabled":True,"destOverride":["http","tls","quic"],
                    "metadataOnly":False,"routeOnly":False}}
            created=api("/panel/api/inbounds/add",inbound).get("obj") or {}
            inbound_id=created.get("id")
            if not inbound_id:
                rows=api("/panel/api/inbounds/list").get("obj") or []
                moon=next((row for row in rows if row.get("remark")=="Moon VLESS TLS"),None)
                inbound_id=moon and moon.get("id")
            if not inbound_id: raise RuntimeError("3x-ui did not return the inbound id")
        else:
            inbound_id=moon["id"]
            inbound_port=int(moon["port"])

        hosts=api("/panel/api/hosts/byInbound/"+str(inbound_id)).get("obj") or []
        if not any(row.get("remark")=="Moon Direct TLS" for row in hosts):
            api("/panel/api/hosts/add",{"inboundIds":[inbound_id],"remark":"Moon Direct TLS",
                "hosts":[domain],"port":inbound_port,"security":"tls","sni":domain,
                "hostHeader":domain,"tags":["MoonVPN"]})

        rows=api("/panel/api/inbounds/list").get("obj") or []
        moon=next(row for row in rows if row.get("id")==inbound_id)
        settings=moon.get("settings") or {}
        if isinstance(settings,str): settings=json.loads(settings)
        clients=settings.get("clients") or []
        test_email="moon_test_7d"
        if any(client.get("email")==test_email for client in clients):
            api("/panel/api/clients/del/"+
                urllib.parse.quote(test_email,safe=""),method="POST")
        before_links=api("/panel/api/inbounds/allLinks").get("obj") or []
        api("/panel/api/clients/add",{"client":{"email":"moon_test_7d","totalGB":0,
            "expiryTime":int((time.time()+600)*1000),"tgId":0,"limitIp":0,"enable":True},
            "inboundIds":[inbound_id]})
        links=[]
        try:
            after_links=api("/panel/api/inbounds/allLinks").get("obj") or []
            existing=set(before_links)
            links=[link for link in after_links if link not in existing]
            if not links or any("@localhost:" in link for link in links):
                raise RuntimeError("3x-ui generated an invalid client host")
        finally:
            api("/panel/api/clients/del/"+
                urllib.parse.quote(test_email,safe=""),method="POST")
        os.makedirs("/var/lib/moonvpn",exist_ok=True)
        with open("/var/lib/moonvpn/3x-ui-test-links.json","w") as output:
            json.dump(links,output)
        os.chmod("/var/lib/moonvpn/3x-ui-test-links.json",0o600)
        with open("/var/lib/moonvpn/3x-ui-inbound-port","w") as output:
            output.write(str(inbound_port))
        os.chmod("/var/lib/moonvpn/3x-ui-inbound-port",0o600)
        rows=api("/panel/api/inbounds/list").get("obj") or []
        moon=next(row for row in rows if row.get("id")==inbound_id)
        settings=moon.get("settings") or {}
        if isinstance(settings,str): settings=json.loads(settings)
        if any(client.get("email")==test_email for client in settings.get("clients",[])):
            raise RuntimeError("The temporary 3x-ui test client was not deleted")
        PY_PROVISION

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
        printf 'MOON_INBOUND=VLESS_TLS:%s\n' "${'$'}inbound_port"
        printf '%s\n' 'MOON_DELIVERY_EVIDENCE=host,subscription,endpoint,user_deleted'
        printf 'MOON_PANEL_URL=https://%s:%s/%s/\n' "${'$'}public_host" "${'$'}panel_port" "${'$'}web_path"
    """.trimIndent()

    fun verifySelected(
        host64: String,
        mainAddress64: String,
        spec64: String,
        relayEnabled: Boolean = false
    ): String = """
        set -euo pipefail
        test -x /usr/local/x-ui/x-ui; test -s /etc/x-ui/x-ui.db
        test -s /etc/x-ui/install-result.env
        set +u; . /etc/x-ui/install-result.env; set -u
        systemctl is-enabled --quiet x-ui; systemctl is-active --quiet x-ui
        test -n "${'$'}{XUI_API_TOKEN:-}"; test -n "${'$'}{XUI_WEB_BASE_PATH:-}"
        web_path="${'$'}{XUI_WEB_BASE_PATH#/}"
        web_path="${'$'}{web_path%/}"
        public_host=${'$'}(printf '%s' '$host64' | base64 -d)
        main_address=${'$'}(printf '%s' '$mainAddress64' | base64 -d)
        test -n "${'$'}public_host"; test -n "${'$'}main_address"; test -n '$spec64'
        cert=${'$'}(/usr/local/x-ui/x-ui setting -getCert true | \
          awk -F': ' '/cert:/{print ${'$'}2}' | tr -d '[:space:]')
        key=${'$'}(/usr/local/x-ui/x-ui setting -getCert true | \
          awk -F': ' '/key:/{print ${'$'}2}' | tr -d '[:space:]')
        test -s "${'$'}cert"; test -s "${'$'}key"
        curl -kfsS "https://127.0.0.1:${'$'}XUI_PANEL_PORT/${'$'}web_path/" >/dev/null
        ss -lnt | grep -q ":${'$'}XUI_PANEL_PORT "
        export MOON_XUI_BASE="https://127.0.0.1:${'$'}XUI_PANEL_PORT/${'$'}web_path"
        export MOON_XUI_TOKEN="${'$'}XUI_API_TOKEN" MOON_XUI_DOMAIN="${'$'}public_host"
        export MOON_XUI_MAIN_ADDRESS="${'$'}main_address"
        export MOON_XUI_RELAY_ENABLED="${if (relayEnabled) "1" else "0"}"
        export MOON_XUI_CERT="${'$'}cert" MOON_XUI_KEY="${'$'}key"
        export MOON_XUI_SPEC64='$spec64' MOON_XUI_ACTION=verify-or-provision
        python3 - <<'PY_SELECTED_VERIFY'
${ThreeXUiProvisioningPython.script.prependIndent("        ")}
        PY_SELECTED_VERIFY
        printf 'MOON_PANEL_URL=https://%s:%s/%s/\n' \
          "${'$'}public_host" "${'$'}XUI_PANEL_PORT" "${'$'}web_path"
    """.trimIndent()

    val verify = """
        set -euo pipefail
        test -x /usr/local/x-ui/x-ui; test -s /etc/x-ui/x-ui.db
        test -s /etc/x-ui/install-result.env
        set +u; . /etc/x-ui/install-result.env; set -u
        systemctl is-enabled --quiet x-ui; systemctl is-active --quiet x-ui
        test -n "${'$'}{XUI_API_TOKEN:-}"; test -n "${'$'}{XUI_WEB_BASE_PATH:-}"
        test -n "${'$'}{XUI_PANEL_PORT:-}"
        web_path="${'$'}{XUI_WEB_BASE_PATH#/}"
        web_path="${'$'}{web_path%/}"
        cert=${'$'}(/usr/local/x-ui/x-ui setting -getCert true | \
          awk -F': ' '/cert:/{print ${'$'}2}' | tr -d '[:space:]')
        key=${'$'}(/usr/local/x-ui/x-ui setting -getCert true | \
          awk -F': ' '/key:/{print ${'$'}2}' | tr -d '[:space:]')
        test -s "${'$'}cert"; test -s "${'$'}key"
        curl -kfsS "https://127.0.0.1:${'$'}XUI_PANEL_PORT/${'$'}web_path/" >/dev/null
        ss -lnt | grep -q ":${'$'}XUI_PANEL_PORT "

        if [ -s /var/lib/moonvpn/3x-ui-provisioning.json ]; then
          state_fields=${'$'}(python3 - <<'PY_STATE'
${ThreeXUiStateFieldsPython.script.prependIndent("        ")}
        PY_STATE
          )
          public_host=${'$'}(printf '%s\n' "${'$'}state_fields" | sed -n '1p')
          main_address=${'$'}(printf '%s\n' "${'$'}state_fields" | sed -n '2p')
          relay_enabled=${'$'}(printf '%s\n' "${'$'}state_fields" | sed -n '3p')
          export MOON_XUI_BASE="https://127.0.0.1:${'$'}XUI_PANEL_PORT/${'$'}web_path"
          export MOON_XUI_TOKEN="${'$'}XUI_API_TOKEN" MOON_XUI_DOMAIN="${'$'}public_host"
          export MOON_XUI_MAIN_ADDRESS="${'$'}main_address"
          export MOON_XUI_RELAY_ENABLED="${'$'}relay_enabled"
          export MOON_XUI_CERT="${'$'}cert" MOON_XUI_KEY="${'$'}key"
          export MOON_XUI_ACTION=verify
          python3 - <<'PY_SELECTED_VERIFY'
${ThreeXUiProvisioningPython.script.prependIndent("        ")}
        PY_SELECTED_VERIFY
          printf 'MOON_PANEL_URL=https://%s:%s/%s/\n' \
            "${'$'}public_host" "${'$'}XUI_PANEL_PORT" "${'$'}web_path"
          exit 0
        fi

        inbound_port=${'$'}(cat /var/lib/moonvpn/3x-ui-inbound-port)
        ss -lnt | grep -q ":${'$'}inbound_port "
        export MOON_VERIFY_BASE="https://127.0.0.1:${'$'}XUI_PANEL_PORT/${'$'}web_path"
        export MOON_VERIFY_TOKEN="${'$'}XUI_API_TOKEN"
        python3 - <<'PY_VERIFY'
        import json, os, secrets, ssl, time, urllib.parse, urllib.request
        base=os.environ["MOON_VERIFY_BASE"].rstrip("/")
        token=os.environ["MOON_VERIFY_TOKEN"]
        def api(path,data=None,method=None):
            body=None if data is None else json.dumps(data,separators=(",", ":")).encode()
            request=urllib.request.Request(base+path,data=body,
                headers={"Authorization":"Bearer "+token,"Content-Type":"application/json"},
                method=method or ("POST" if body is not None else "GET"))
            with urllib.request.urlopen(request,context=ssl._create_unverified_context(),timeout=30) as r:
                result=json.load(r)
            if result.get("success") is False:
                raise RuntimeError(result.get("msg") or path+" failed")
            return result
        inbounds=api("/panel/api/inbounds/list").get("obj") or []
        moon=next((row for row in inbounds if row.get("remark")=="Moon VLESS TLS"),None)
        assert moon is not None
        assert len(api("/panel/api/hosts/byInbound/"+str(moon["id"])).get("obj") or []) >= 1
        settings=moon["settings"]
        if isinstance(settings,str): settings=json.loads(settings)
        if any(client.get("email")=="moon_test_7d" for client in settings.get("clients",[])):
            api("/panel/api/clients/del/moon_test_7d",method="POST")
        test_email="moon_verify_"+secrets.token_hex(4)
        before_links=api("/panel/api/inbounds/allLinks").get("obj") or []
        links=[]
        try:
            api("/panel/api/clients/add",{"client":{"email":test_email,"totalGB":0,
                "expiryTime":int((time.time()+600)*1000),"tgId":0,"limitIp":0,"enable":True},
                "inboundIds":[moon["id"]]})
            after_links=api("/panel/api/inbounds/allLinks").get("obj") or []
            existing=set(before_links)
            links=[link for link in after_links if link not in existing]
            assert links and all("@localhost:" not in link for link in links)
        finally:
            api("/panel/api/clients/del/"+
                urllib.parse.quote(test_email,safe=""),method="POST")
        refreshed=api("/panel/api/inbounds/get/"+str(moon["id"])).get("obj") or {}
        refreshed_settings=refreshed.get("settings") or {}
        if isinstance(refreshed_settings,str): refreshed_settings=json.loads(refreshed_settings)
        assert all(client.get("email") not in ("moon_test_7d",test_email)
            for client in refreshed_settings.get("clients",[]))
        with open("/var/lib/moonvpn/3x-ui-test-links.json","w") as output:
            json.dump(links,output)
        os.chmod("/var/lib/moonvpn/3x-ui-test-links.json",0o600)
        PY_VERIFY
        test -s /var/lib/moonvpn/3x-ui-test-links.json
        test -s /var/lib/moonvpn/3x-ui-domain
        public_host=${'$'}(cat /var/lib/moonvpn/3x-ui-domain)
        printf 'MOON_INBOUND=VLESS_TLS:%s\n' "${'$'}inbound_port"
        printf '%s\n' 'MOON_DELIVERY_EVIDENCE=host,subscription,endpoint,user_deleted'
        printf 'MOON_PANEL_URL=https://%s:%s/%s/\n' \
          "${'$'}public_host" "${'$'}XUI_PANEL_PORT" "${'$'}web_path"
    """.trimIndent()

    val cleanupNewInstall = """
        set -eu
        test -f $OWNERSHIP_MARKER || exit 0
        systemctl disable --now x-ui 2>/dev/null || true
        rm -rf -- /etc/x-ui /usr/local/x-ui
        rm -f -- /usr/bin/x-ui /etc/default/x-ui /etc/systemd/system/x-ui.service
        rm -f -- $OWNERSHIP_MARKER /var/lib/moonvpn/3x-ui-test-links.json \
          /var/lib/moonvpn/3x-ui-inbound-port /var/lib/moonvpn/3x-ui-domain \
          /var/lib/moonvpn/3x-ui-provisioning.json
        systemctl daemon-reload
    """.trimIndent()

    fun restore(archive: String): String = """
        set -eu; sha256sum -c "$archive.sha256"
        systemctl stop x-ui 2>/dev/null || true
        tar -C / -xzf "$archive"; systemctl daemon-reload
        systemctl enable --now x-ui
    """.trimIndent()
}
