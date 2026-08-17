package com.moonvpn.freedom.feature.nodes

import com.moonvpn.freedom.data.model.PanelNodeInfo
import com.moonvpn.freedom.data.model.ServerInfo
import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.network.SshCommandResult
import com.moonvpn.freedom.data.server.ServerConnectionInfo

/** Installs an official 3x-ui Node behind a private WireGuard management link. */
class ThreeXUiNodeManager(
    private val executor: SshCommandExecutor = SshCommandExecutor()
) : PanelNodeManager {
    override fun supports(panelName: String): Boolean =
        panelName.contains("3x-ui", true) || panelName.contains("3x ui", true)

    override suspend fun addNode(panelServer: ServerInfo, input: NodeSetupInput): PanelNodeResult {
        val errors = NodeSetupValidator.errors(input)
        if (errors.isNotEmpty()) return PanelNodeResult(false, errors.joinToString("\n"))
        val slot = input.coreConfigId.toInt()
        if (slot !in 1..200) return PanelNodeResult(false, "Core configuration ID must be between 1 and 200.")
        val servicePort = input.servicePort.toInt()
        val tunnelPort = input.apiPort.toInt()
        val iface = "moonnode$slot"
        val panelIp = "10.79.$slot.1"
        val nodeIp = "10.79.$slot.2"
        val panel = panelServer.connection()
        val node = ServerConnectionInfo(
            host = input.address.trim(), port = input.sshPort.toInt(),
            username = input.sshUsername.trim(), password = input.sshPassword
        )
        val panelKey = prepareKey(panel, iface)
            ?: return PanelNodeResult(false, "Could not prepare the panel-side Node tunnel key.")
        val nodeKey = prepareKey(node, iface)
            ?: return PanelNodeResult(false, "Could not prepare the Node-side tunnel key.")
        val nodeTunnel = executor.executeDetailedAsRoot(
            node, tunnelCommand(iface, nodeIp, panelIp, tunnelPort, panelKey, panelServer.ip), 300
        )
        if (!nodeTunnel.success) return failure("Node-side encrypted tunnel setup failed.", nodeTunnel)
        val panelTunnel = executor.executeDetailedAsRoot(
            panel, tunnelCommand(iface, panelIp, nodeIp, tunnelPort, nodeKey, input.address.trim()), 300
        )
        if (!panelTunnel.success) return failure("Panel-side encrypted tunnel setup failed.", panelTunnel)

        val install = executor.executeDetailedAsRoot(
            node, installAndVerifyNodeCommand(slot, iface, nodeIp, servicePort), timeoutSeconds = 1_400
        )
        val bundle = marker(install.stdout, "MOON_3X_NODE_BUNDLE=")
        if (!install.success || bundle == null) return failure("Official 3x-ui Node setup failed.", install)
        val register = executor.executeDetailedAsRoot(
            panel, registerNodeCommand(input.name.trim(), nodeIp),
            standardInput = bundle + "\n", timeoutSeconds = 240
        )
        val nodeId = marker(register.stdout, "MOON_NODE_ID=")
        if (!register.success || nodeId == null) return failure("3x-ui could not register or probe the Node.", register)
        return PanelNodeResult(
            true,
            "3x-ui Node, private management tunnel, inbound, Host and disposable seven-day client were verified.",
            node = PanelNodeInfo(
                id = nodeId, name = input.name.trim(), address = input.address.trim(),
                sshUsername = input.sshUsername.trim(), sshPassword = input.sshPassword,
                sshPort = input.sshPort.toInt(), servicePort = servicePort,
                apiPort = tunnelPort, coreConfigId = slot, status = "online"
            )
        )
    }

    private suspend fun prepareKey(server: ServerConnectionInfo, iface: String): String? {
        val result = executor.executeDetailedAsRoot(server, """
            set -euo pipefail
            command -v wg >/dev/null 2>&1 || { export DEBIAN_FRONTEND=noninteractive; apt-get update -qq; apt-get install -y -qq wireguard-tools; }
            install -d -m 700 /etc/wireguard
            test -s /etc/wireguard/$iface.key || { umask 077; wg genkey > /etc/wireguard/$iface.key; }
            chmod 600 /etc/wireguard/$iface.key
            wg pubkey < /etc/wireguard/$iface.key
        """.trimIndent(), 300)
        return result.stdout.lineSequence().map(String::trim)
            .lastOrNull { it.matches(Regex("^[A-Za-z0-9+/]{43}=$")) }
    }

    private fun tunnelCommand(
        iface: String, localIp: String, peerIp: String, port: Int,
        peerKey: String, endpoint: String
    ) = """
        set -euo pipefail
        cat > /etc/wireguard/$iface.conf <<EOF
        [Interface]
        Address = $localIp/30
        PrivateKey = ${'$'}(cat /etc/wireguard/$iface.key)
        ListenPort = $port
        [Peer]
        PublicKey = $peerKey
        AllowedIPs = $peerIp/32
        Endpoint = $endpoint:$port
        PersistentKeepalive = 20
        EOF
        chmod 600 /etc/wireguard/$iface.conf
        systemctl enable wg-quick@$iface >/dev/null 2>&1
        systemctl restart wg-quick@$iface
        for attempt in 1 2 3 4 5 6; do
          ping -c 1 -W 1 $peerIp >/dev/null 2>&1 || true
          now=${'$'}(date +%s)
          wg show $iface latest-handshakes | awk -v now="${'$'}now" '{if(${'$'}2>0 && now-${'$'}2<90) ok=1} END{exit !ok}' && exit 0
          sleep 3
        done
        echo 'No fresh encrypted Node tunnel handshake.' >&2; exit 46
    """.trimIndent()

    private fun installAndVerifyNodeCommand(slot: Int, iface: String, tunnelIp: String, servicePort: Int) = """
        set -euo pipefail
        if [ ! -s /etc/x-ui/install-result.env ]; then
          panel_port=${'$'}(python3 - <<'PY_PORT'
        import socket
        s=socket.socket(); s.bind(('',0)); print(s.getsockname()[1]); s.close()
        PY_PORT
          )
          web_path="moon-node-${'$'}(openssl rand -hex 12)"
          username="moonnode_${'$'}(openssl rand -hex 5)"
          password=${'$'}(openssl rand -base64 30 | tr -d '/+=' | cut -c1-28)
          curl -fsSL https://raw.githubusercontent.com/MHSanaei/3x-ui/master/install.sh -o /tmp/moon-3x-node.sh
          chmod 700 /tmp/moon-3x-node.sh
          XUI_NONINTERACTIVE=1 XUI_USERNAME="${'$'}username" XUI_PASSWORD="${'$'}password" \
            XUI_PANEL_PORT="${'$'}panel_port" XUI_WEB_BASE_PATH="${'$'}web_path" \
            XUI_SSL_MODE=none XUI_ENABLE_FAIL2BAN=false timeout 1200 bash /tmp/moon-3x-node.sh \
            >/var/log/moonvpn-3x-node-install.log 2>&1
          rm -f /tmp/moon-3x-node.sh
        fi
        . /etc/x-ui/install-result.env
        systemctl is-active --quiet x-ui; test -n "${'$'}XUI_API_TOKEN"
        export MOON_BASE="http://127.0.0.1:${'$'}XUI_PANEL_PORT/${'$'}XUI_WEB_BASE_PATH"
        export MOON_TOKEN="${'$'}XUI_API_TOKEN" MOON_PUBLIC_HOST='${'$'}HOSTNAME' MOON_SERVICE_PORT='$servicePort'
        python3 - <<'PY_NODE'
        import json,os,secrets,socket,time,urllib.parse,urllib.request
        base=os.environ['MOON_BASE'].replace('//panel','/panel').rstrip('/'); token=os.environ['MOON_TOKEN']; port=int(os.environ['MOON_SERVICE_PORT'])
        public=os.popen("hostname -I | awk '{print $1}'").read().strip()
        def api(path,data=None):
            body=None if data is None else json.dumps(data,separators=(',',':')).encode()
            req=urllib.request.Request(base+path,data=body,headers={'Authorization':'Bearer '+token,'Content-Type':'application/json'},method='POST' if body is not None else 'GET')
            with urllib.request.urlopen(req,timeout=40) as response: result=json.load(response)
            if result.get('success') is False: raise RuntimeError(result.get('msg') or path)
            return result
        existing=api('/panel/api/inbounds/list').get('obj') or []
        if existing: raise RuntimeError('Refusing to overwrite existing Node inbounds')
        inbound={'enable':True,'remark':'Moon Node VLESS TCP','listen':'','port':port,'protocol':'vless','expiryTime':0,'total':0,'settings':{'clients':[],'decryption':'none','fallbacks':[]},'streamSettings':{'network':'tcp','security':'none','tcpSettings':{'acceptProxyProtocol':False,'header':{'type':'none'}}},'sniffing':{'enabled':True,'destOverride':['http','tls','quic'],'metadataOnly':False,'routeOnly':False}}
        created=api('/panel/api/inbounds/add',inbound).get('obj') or {}
        inbound_id=created.get('id') or next(x['id'] for x in api('/panel/api/inbounds/list').get('obj') if x.get('remark')=='Moon Node VLESS TCP')
        api('/panel/api/hosts/add',{'inboundIds':[inbound_id],'remark':'Moon Node Direct','hosts':[public],'port':port,'security':'none','tags':['MoonVPN','Node']})
        email='moon_node_test_'+secrets.token_hex(4)
        api('/panel/api/clients/add',{'client':{'email':email,'totalGB':0,'expiryTime':int((time.time()+604800)*1000),'tgId':0,'limitIp':0,'enable':True},'inboundIds':[inbound_id]})
        links=api('/panel/api/inbounds/allLinks').get('obj') or []
        if not links or not any('@'+public+':' in link for link in links): raise RuntimeError('Node generated no public link')
        api('/panel/api/clients/del/'+urllib.parse.quote(email,safe='')+'?keepTraffic=0',{})
        if any(x.get('email')==email for x in (api('/panel/api/clients/list').get('obj') or [])): raise RuntimeError('Node test client remained')
        PY_NODE
        ss -lntH | awk '{print ${'$'}4}' | grep -Eq '(^|:)$servicePort${'$'}'
        EXT=${'$'}(ip route show default | awk '{print ${'$'}5; exit}')
        iptables -C INPUT -i $iface -p tcp --dport "${'$'}XUI_PANEL_PORT" -m comment --comment moonvpn-node-$slot-panel -j ACCEPT 2>/dev/null || iptables -I INPUT 1 -i $iface -p tcp --dport "${'$'}XUI_PANEL_PORT" -m comment --comment moonvpn-node-$slot-panel -j ACCEPT
        iptables -C INPUT -i "${'$'}EXT" -p tcp --dport "${'$'}XUI_PANEL_PORT" -m comment --comment moonvpn-node-$slot-panel -j REJECT 2>/dev/null || iptables -A INPUT -i "${'$'}EXT" -p tcp --dport "${'$'}XUI_PANEL_PORT" -m comment --comment moonvpn-node-$slot-panel -j REJECT
        install -d -m 700 /var/lib/moonvpn
        printf '%s\n%s\n%s\n' "${'$'}XUI_PANEL_PORT" "${'$'}XUI_WEB_BASE_PATH" "${'$'}XUI_API_TOKEN" | base64 -w0 | sed 's/^/MOON_3X_NODE_BUNDLE=/'
        printf '\n'
    """.trimIndent()

    private fun registerNodeCommand(name: String, tunnelIp: String) = """
        set -euo pipefail
        IFS= read -r bundle
        printf '%s' "${'$'}bundle" | base64 -d > /tmp/moon-node-bundle
        chmod 600 /tmp/moon-node-bundle
        . /etc/x-ui/install-result.env
        export MOON_PANEL_BASE="https://127.0.0.1:${'$'}XUI_PANEL_PORT/${'$'}XUI_WEB_BASE_PATH"
        export MOON_PANEL_TOKEN="${'$'}XUI_API_TOKEN" MOON_NODE_NAME='$name' MOON_NODE_IP='$tunnelIp'
        python3 - <<'PY_REGISTER'
        import json,os,ssl,time,urllib.request
        panel_port,node_path,node_token=open('/tmp/moon-node-bundle').read().splitlines()
        base=os.environ['MOON_PANEL_BASE'].replace('//panel','/panel').rstrip('/'); token=os.environ['MOON_PANEL_TOKEN']; ctx=ssl._create_unverified_context()
        def api(path,data=None):
            body=None if data is None else json.dumps(data,separators=(',',':')).encode()
            request=urllib.request.Request(base+path,data=body,headers={'Authorization':'Bearer '+token,'Content-Type':'application/json'},method='POST' if body is not None else 'GET')
            with urllib.request.urlopen(request,context=ctx,timeout=40) as response: result=json.load(response)
            if result.get('success') is False: raise RuntimeError(result.get('msg') or path)
            return result
        payload={'name':os.environ['MOON_NODE_NAME'],'remark':'MoonVPN private WireGuard Node','scheme':'http','address':os.environ['MOON_NODE_IP'],'port':int(panel_port),'basePath':'/'+node_path.strip('/'),'apiToken':node_token,'clearApiToken':False,'enable':True,'allowPrivateAddress':True}
        api('/panel/api/nodes/test',payload)
        for row in api('/panel/api/nodes/list').get('obj') or []:
            if row.get('name')==payload['name']: api('/panel/api/nodes/del/'+str(row['id']),{})
        api('/panel/api/nodes/add',payload)
        for _ in range(30):
            rows=api('/panel/api/nodes/list').get('obj') or []
            node=next((x for x in rows if x.get('name')==payload['name']),None)
            if node:
                api('/panel/api/nodes/probe/'+str(node['id']),{})
                time.sleep(2)
                node=next(x for x in (api('/panel/api/nodes/list').get('obj') or []) if x['id']==node['id'])
                if node.get('status')=='online': print('MOON_NODE_ID='+str(node['id'])); break
            time.sleep(2)
        else: raise RuntimeError('3x-ui did not report the Node online')
        PY_REGISTER
        rm -f /tmp/moon-node-bundle
    """.trimIndent()

    private fun ServerInfo.connection() = ServerConnectionInfo(
        host = ip, port = sshPort, username = sshUsername, password = sshPassword,
        domain = domain, panelUsername = panelUsername, panelPassword = panelPassword
    )

    private fun failure(message: String, result: SshCommandResult) =
        PanelNodeResult(false, message, result.error ?: result.stderr.takeLast(4_000))

    private fun marker(output: String, prefix: String): String? = output.lineSequence()
        .map(String::trim).lastOrNull { it.startsWith(prefix) }
        ?.substringAfter(prefix)?.takeIf(String::isNotBlank)
}
