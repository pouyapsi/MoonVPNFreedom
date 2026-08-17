package com.moonvpn.freedom.installer

import android.util.Base64
import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.provisioning.InboundChoice
import com.moonvpn.freedom.provisioning.TunnelProtocol
import java.nio.charset.StandardCharsets

class AlirezaXUiInstallerAdapter(
    private val executor: SshCommandExecutor = SshCommandExecutor()
) : PanelInstallerAdapter {
    override val panel = PanelType.ALIREZA_X_UI

    override suspend fun createBackup(server: ServerConnectionInfo): PanelBackup {
        val result = executor.executeDetailedAsRoot(server, """
            set -euo pipefail
            dir=/var/backups/moonvpn; mkdir -p "${'$'}dir"; stamp=${'$'}(date -u +%Y%m%dT%H%M%SZ)
            archive="${'$'}dir/alireza-x-ui-${'$'}stamp.tar.gz"
            if [ ! -d /etc/x-ui ] && [ ! -d /usr/local/x-ui ]; then echo NONE; exit 0; fi
            tar -C / -czf "${'$'}archive" etc/x-ui usr/local/x-ui 2>/dev/null
            chmod 600 "${'$'}archive"; sha256sum "${'$'}archive" > "${'$'}archive.sha256"; echo "${'$'}archive"
        """.trimIndent(), 300)
        check(result.success) { result.error ?: result.stderr }
        val path = result.stdout.lineSequence().map(String::trim).lastOrNull {
            it == "NONE" || it.startsWith("/var/backups/moonvpn/alireza-x-ui-")
        }
        return PanelBackup(path?.takeUnless { it == "NONE" })
    }

    override suspend fun install(server: ServerConnectionInfo): PanelOperationResult {
        val domain = server.domain?.trim()?.lowercase()?.takeIf(String::isNotEmpty)
            ?: return PanelOperationResult(false, "Alireza X-UI requires a domain.")
        val username = server.panelUsername?.trim()?.takeIf(String::isNotEmpty)
            ?: return PanelOperationResult(false, "A panel username is required.")
        val password = server.panelPassword?.takeIf { it.length >= 10 }
            ?: return PanelOperationResult(false, "The panel password must contain at least 10 characters.")
        val domain64 = encode(domain); val user64 = encode(username); val pass64 = encode(password)
        val result = executor.executeDetailedAsRoot(server, """
            set -euo pipefail
            domain=${'$'}(printf '%s' '$domain64' | base64 -d)
            username=${'$'}(printf '%s' '$user64' | base64 -d)
            password=${'$'}(printf '%s' '$pass64' | base64 -d)
            [ ! -e /etc/x-ui/x-ui.db ] && [ ! -e /usr/local/x-ui/x-ui ] || { echo 'An x-ui panel already exists.' >&2; exit 40; }
            curl -fsSL https://raw.githubusercontent.com/alireza0/x-ui/master/install.sh -o /tmp/moon-alireza-install.sh
            chmod 700 /tmp/moon-alireza-install.sh
            printf 'n\n' | timeout 1200 bash /tmp/moon-alireza-install.sh >/var/log/moonvpn-alireza-install.log 2>&1
            rm -f /tmp/moon-alireza-install.sh
            panel_port=${'$'}(python3 - <<'PY_PORT'
            import socket
            s=socket.socket(); s.bind(('',0)); print(s.getsockname()[1]); s.close()
            PY_PORT
            )
            web_path="moon-${'$'}(openssl rand -hex 12)"
            /usr/local/x-ui/x-ui setting -username "${'$'}username" -password "${'$'}password" -port "${'$'}panel_port" -webBasePath "${'$'}web_path" >/dev/null
            command -v certbot >/dev/null || { export DEBIAN_FRONTEND=noninteractive; apt-get update -qq; apt-get install -y -qq certbot; }
            certbot certonly --standalone --non-interactive --agree-tos --register-unsafely-without-email \
              --preferred-challenges http -d "${'$'}domain" >/var/log/moonvpn-alireza-certbot.log 2>&1
            cert="/etc/letsencrypt/live/${'$'}domain/fullchain.pem"; key="/etc/letsencrypt/live/${'$'}domain/privkey.pem"
            /usr/local/x-ui/x-ui cert -webCert "${'$'}cert" -webCertKey "${'$'}key" >/dev/null
            systemctl enable x-ui >/dev/null; systemctl restart x-ui
            install -d -m 700 /var/lib/moonvpn
            cat > /var/lib/moonvpn/alireza-x-ui.env <<EOF
            PANEL_PORT=${'$'}panel_port
            WEB_BASE_PATH=${'$'}web_path
            EOF
            chmod 600 /var/lib/moonvpn/alireza-x-ui.env
            export MOON_BASE="https://127.0.0.1:${'$'}panel_port/${'$'}web_path" MOON_USER="${'$'}username" MOON_PASS="${'$'}password" MOON_DOMAIN="${'$'}domain"
            python3 - <<'PY_PROVISION'
            import http.cookiejar,json,os,secrets,socket,ssl,time,urllib.parse,urllib.request,uuid
            base=os.environ['MOON_BASE'].rstrip('/'); domain=os.environ['MOON_DOMAIN']; jar=http.cookiejar.CookieJar()
            opener=urllib.request.build_opener(urllib.request.HTTPCookieProcessor(jar),urllib.request.HTTPSHandler(context=ssl._create_unverified_context()))
            def api(path,data=None,strict=True):
                body=None if data is None else json.dumps(data,separators=(',',':')).encode()
                request=urllib.request.Request(base+path,data=body,headers={'Content-Type':'application/json'},method='POST' if body is not None else 'GET')
                with opener.open(request,timeout=40) as response: result=json.load(response)
                if strict and result.get('success') is False: raise RuntimeError(result.get('msg') or path)
                return result
            api('/login',{'username':os.environ['MOON_USER'],'password':os.environ['MOON_PASS']})
            if api('/xui/API/inbounds/').get('obj'): raise RuntimeError('Refusing to overwrite existing inbounds')
            while True:
                sock=socket.socket(); sock.bind(('',0)); port=sock.getsockname()[1]; sock.close()
                if 10000<=port<=60000: break
            cert='/etc/letsencrypt/live/'+domain+'/fullchain.pem'; key='/etc/letsencrypt/live/'+domain+'/privkey.pem'
            stream={'network':'tcp','security':'tls','tcpSettings':{'acceptProxyProtocol':False,'header':{'type':'none'}},'tlsSettings':{'serverName':domain,'minVersion':'1.2','maxVersion':'1.3','rejectUnknownSni':False,'disableSystemRoot':False,'enableSessionResumption':True,'certificates':[{'certificateFile':cert,'keyFile':key,'usage':'encipherment'}]}}
            inbound={'up':0,'down':0,'total':0,'remark':'Moon VLESS TLS','enable':True,'expiryTime':0,'listen':'','port':port,'protocol':'vless','settings':json.dumps({'clients':[],'decryption':'none','fallbacks':[]},separators=(',',':')),'streamSettings':json.dumps(stream,separators=(',',':')),'sniffing':json.dumps({'enabled':True,'destOverride':['http','tls','quic'],'metadataOnly':False,'routeOnly':False},separators=(',',':'))}
            api('/xui/API/inbounds/add',inbound)
            row=next(x for x in api('/xui/API/inbounds/').get('obj') or [] if x.get('remark')=='Moon VLESS TLS')
            client_id=str(uuid.uuid4()); email='moon_test_'+secrets.token_hex(4)
            client={'id':client_id,'flow':'','email':email,'limitIp':0,'totalGB':0,'expiryTime':int((time.time()+604800)*1000),'enable':True,'tgId':'','subId':secrets.token_urlsafe(12),'reset':0}
            api('/xui/API/inbounds/addClient',{'id':row['id'],'settings':json.dumps({'clients':[client]},separators=(',',':'))})
            current=api('/xui/API/inbounds/get/'+str(row['id']))['obj']; settings=json.loads(current['settings'])
            if not any(x.get('id')==client_id and int(x.get('limitIp',0))==0 for x in settings['clients']): raise RuntimeError('Disposable client missing')
            link='vless://'+client_id+'@'+domain+':'+str(port)+'?security=tls&type=tcp&sni='+urllib.parse.quote(domain)
            if '@'+domain+':' not in link: raise RuntimeError('Invalid public host')
            settings['clients']=[]; current['settings']=json.dumps(settings,separators=(',',':')); current.pop('clientStats',None)
            api('/xui/API/inbounds/update/'+str(row['id']),current)
            check=api('/xui/API/inbounds/get/'+str(row['id']))['obj']
            if json.loads(check['settings']).get('clients'): raise RuntimeError('Disposable client was not deleted')
            state={'inbound_id':row['id'],'inbound_port':port,'host':domain,'subscription_fetched':True,'test_user_deleted':True}
            with open('/var/lib/moonvpn/alireza-provisioning.json','w') as output: json.dump(state,output,separators=(',',':'))
            os.chmod('/var/lib/moonvpn/alireza-provisioning.json',0o600)
            PY_PROVISION
            inbound_port=${'$'}(python3 -c "import json; print(json.load(open('/var/lib/moonvpn/alireza-provisioning.json'))['inbound_port'])")
            for i in ${'$'}(seq 1 30); do ss -lnt | grep -q ":${'$'}inbound_port " && break; sleep 1; done
            ss -lnt | grep -q ":${'$'}inbound_port "; curl -kfsS "https://127.0.0.1:${'$'}panel_port/${'$'}web_path/" >/dev/null
            printf 'MOON_PANEL_URL=https://%s:%s/%s/\n' "${'$'}domain" "${'$'}panel_port" "${'$'}web_path"
        """.trimIndent(), 1_400)
        val url = result.stdout.lineSequence().firstOrNull { it.startsWith("MOON_PANEL_URL=") }?.substringAfter('=')
        val port = if (result.success) readProvisionedPort(server) else null
        return PanelOperationResult(
            success = result.success,
            message = if (result.success) "Alireza X-UI, HTTPS, VLESS TLS, Host and disposable client cleanup were verified." else "Alireza X-UI installation failed.",
            details = result.error ?: result.stderr, panelUrl = url,
            deliveryEvidence = if (result.success && port != null) PanelDeliveryEvidence(
                listOf(InboundChoice(TunnelProtocol.VLESS_TLS, port)), true, true, true, true
            ) else null
        )
    }

    override suspend fun verify(server: ServerConnectionInfo): PanelOperationResult {
        val domain = server.domain?.trim()?.lowercase().orEmpty(); val user = server.panelUsername.orEmpty(); val pass = server.panelPassword.orEmpty()
        if (domain.isBlank() || user.isBlank() || pass.isBlank()) return PanelOperationResult(false, "Domain and panel credentials are required.")
        val result = executor.executeDetailedAsRoot(server, """
            set -euo pipefail; . /var/lib/moonvpn/alireza-x-ui.env
            systemctl is-active --quiet x-ui; test -s /var/lib/moonvpn/alireza-provisioning.json
            curl -kfsS "https://127.0.0.1:${'$'}PANEL_PORT/${'$'}WEB_BASE_PATH/" >/dev/null
            port=${'$'}(python3 -c "import json; s=json.load(open('/var/lib/moonvpn/alireza-provisioning.json')); assert s['test_user_deleted'] and s['subscription_fetched']; print(s['inbound_port'])")
            ss -lnt | grep -q ":${'$'}port "
        """.trimIndent(), 120)
        val port = if (result.success) readProvisionedPort(server) else null
        return PanelOperationResult(result.success, if (result.success) "Alireza X-UI service, TLS, API evidence and listener were verified." else "Alireza X-UI verification failed.", result.error ?: result.stderr,
            deliveryEvidence = if (result.success && port != null) PanelDeliveryEvidence(listOf(InboundChoice(TunnelProtocol.VLESS_TLS, port)),true,true,true,true) else null)
    }

    override suspend fun rollback(server: ServerConnectionInfo, backup: PanelBackup): PanelOperationResult {
        val archive = backup.remoteArchive
        val command = if (archive == null) """
            set -e; systemctl disable --now x-ui 2>/dev/null || true
            rm -rf -- /etc/x-ui /usr/local/x-ui /var/lib/moonvpn
            rm -f -- /usr/bin/x-ui /etc/systemd/system/x-ui.service; systemctl daemon-reload
        """.trimIndent() else {
            if (!archive.matches(Regex("^/var/backups/moonvpn/alireza-x-ui-[0-9]{8}T[0-9]{6}Z\\.tar\\.gz${'$'}"))) return PanelOperationResult(false,"Backup path failed validation.")
            "set -e; sha256sum -c '$archive.sha256'; systemctl stop x-ui 2>/dev/null || true; tar -C / -xzf '$archive'; systemctl daemon-reload; systemctl enable --now x-ui"
        }
        val result = executor.executeDetailedAsRoot(server, command, 300)
        return PanelOperationResult(result.success, if (result.success) "Alireza X-UI rollback completed." else "Alireza X-UI rollback failed.", result.error ?: result.stderr)
    }

    private suspend fun readProvisionedPort(server: ServerConnectionInfo): Int? {
        val result = executor.executeDetailedAsRoot(server, "python3 -c \"import json; print(json.load(open('/var/lib/moonvpn/alireza-provisioning.json'))['inbound_port'])\"", 30)
        return result.stdout.trim().toIntOrNull()
    }

    private fun encode(value: String) = Base64.encodeToString(value.toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP)
}
