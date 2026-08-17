package com.moonvpn.freedom.feature.nodes

import com.moonvpn.freedom.data.model.PanelNodeInfo
import com.moonvpn.freedom.data.model.ServerInfo
import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.network.SshCommandResult
import com.moonvpn.freedom.data.server.ServerConnectionInfo

/**
 * Runs Marznode only on an encrypted, private WireGuard management address.
 * The gRPC management port is never bound to the Node's public address.
 */
class MarzneshinNodeManager(
    private val executor: SshCommandExecutor = SshCommandExecutor()
) : PanelNodeManager {
    override fun supports(panelName: String): Boolean =
        panelName.contains("marzneshin", ignoreCase = true)

    override suspend fun addNode(
        panelServer: ServerInfo,
        input: NodeSetupInput
    ): PanelNodeResult {
        val validation = NodeSetupValidator.errors(input)
        if (validation.isNotEmpty()) return PanelNodeResult(false, validation.joinToString("\n"))
        if (panelServer.panelUsername.isBlank() || panelServer.panelPassword.isBlank()) {
            return PanelNodeResult(false, "Marzneshin panel credentials are missing from the saved server.")
        }
        val slot = input.coreConfigId.toInt()
        if (slot !in 1..200) {
            return PanelNodeResult(false, "For Marzneshin, Core configuration ID must be between 1 and 200.")
        }
        val servicePort = input.servicePort.toInt()
        val tunnelPort = input.apiPort.toInt()
        val iface = "moonnode$slot"
        val mainTunnelIp = "10.79.$slot.1"
        val nodeTunnelIp = "10.79.$slot.2"
        val panel = panelServer.connection()
        val node = ServerConnectionInfo(
            host = input.address.trim(), port = input.sshPort.toInt(),
            username = input.sshUsername.trim(), password = input.sshPassword
        )

        val mainKey = prepareKey(panel, iface)
            ?: return PanelNodeResult(false, "Could not prepare the panel-side Node tunnel key.")
        val nodeKey = prepareKey(node, iface)
            ?: return PanelNodeResult(false, "Could not prepare the Node-side tunnel key.")
        val mainTunnel = executor.executeDetailedAsRoot(
            panel,
            tunnelCommand(iface, mainTunnelIp, nodeTunnelIp, tunnelPort, nodeKey, input.address.trim()),
            timeoutSeconds = 300
        )
        if (!mainTunnel.success) return failure("Panel-side Node tunnel setup failed.", mainTunnel)
        val nodeTunnel = executor.executeDetailedAsRoot(
            node,
            tunnelCommand(iface, nodeTunnelIp, mainTunnelIp, tunnelPort, mainKey, panelServer.ip),
            timeoutSeconds = 300
        )
        if (!nodeTunnel.success) return failure("Node-side encrypted tunnel setup failed.", nodeTunnel)

        val certificateResult = executor.executeDetailedAsRoot(
            panel,
            panelCertificateCommand(),
            standardInput = "${panelServer.panelUsername}\n${panelServer.panelPassword}\n",
            timeoutSeconds = 120
        )
        val certificate64 = marker(certificateResult.stdout, "MOON_CERTIFICATE_B64=")
        if (!certificateResult.success || certificate64 == null) {
            return failure("Marzneshin did not return its Node certificate.", certificateResult)
        }
        val install = executor.executeDetailedAsRoot(
            node,
            nodeInstallCommand(slot, iface, nodeTunnelIp, servicePort),
            standardInput = certificate64 + "\n",
            timeoutSeconds = 1_200
        )
        if (!install.success) return failure("Official Marznode installation failed.", install)

        val register = executor.executeDetailedAsRoot(
            panel,
            registerCommand(input.name.trim(), nodeTunnelIp, servicePort),
            standardInput = "${panelServer.panelUsername}\n${panelServer.panelPassword}\n",
            timeoutSeconds = 180
        )
        if (!register.success) return failure("Marzneshin could not register or synchronize the Node.", register)
        val nodeId = marker(register.stdout, "MOON_NODE_ID=")
            ?: return PanelNodeResult(false, "Marzneshin returned no Node ID.")

        return PanelNodeResult(
            success = true,
            message = "Marznode, its encrypted management tunnel, synchronized inbound and disposable subscription test were verified.",
            node = PanelNodeInfo(
                id = nodeId, name = input.name.trim(), address = input.address.trim(),
                sshUsername = input.sshUsername.trim(), sshPassword = input.sshPassword,
                sshPort = input.sshPort.toInt(), servicePort = servicePort,
                apiPort = tunnelPort, coreConfigId = slot, status = "healthy"
            )
        )
    }

    private suspend fun prepareKey(server: ServerConnectionInfo, iface: String): String? {
        val result = executor.executeDetailedAsRoot(server, """
            set -euo pipefail
            if ! command -v wg >/dev/null 2>&1; then
              export DEBIAN_FRONTEND=noninteractive
              apt-get update -qq; apt-get install -y -qq wireguard-tools
            fi
            install -d -m 700 /etc/wireguard
            if [ ! -s /etc/wireguard/$iface.key ]; then
              umask 077; wg genkey > /etc/wireguard/$iface.key
            fi
            chmod 600 /etc/wireguard/$iface.key
            wg pubkey < /etc/wireguard/$iface.key
        """.trimIndent(), 300)
        return result.stdout.lineSequence().map(String::trim)
            .lastOrNull { it.matches(Regex("^[A-Za-z0-9+/]{43}=$")) }
    }

    private fun tunnelCommand(
        iface: String, localIp: String, peerIp: String, listenPort: Int,
        peerKey: String, endpointHost: String
    ) = """
        set -euo pipefail
        private_key=${'$'}(cat /etc/wireguard/$iface.key)
        cat > /etc/wireguard/$iface.conf <<EOF
        [Interface]
        Address = $localIp/30
        PrivateKey = ${'$'}private_key
        ListenPort = $listenPort

        [Peer]
        PublicKey = $peerKey
        AllowedIPs = $peerIp/32
        Endpoint = $endpointHost:$listenPort
        PersistentKeepalive = 20
        EOF
        chmod 600 /etc/wireguard/$iface.conf
        systemctl enable wg-quick@$iface >/dev/null 2>&1
        systemctl restart wg-quick@$iface
        for attempt in 1 2 3 4 5 6; do
          ping -c 1 -W 1 $peerIp >/dev/null 2>&1 || true
          now=${'$'}(date +%s)
          wg show $iface latest-handshakes | awk -v now="${'$'}now" \
            '{ if (${'$'}2 > 0 && now - ${'$'}2 < 90) ok=1 } END { exit !ok }' && exit 0
          sleep 3
        done
        echo "No fresh encrypted Node-tunnel handshake on UDP/$listenPort." >&2
        exit 46
    """.trimIndent()

    private fun panelCertificateCommand() = """
        set -euo pipefail
        IFS= read -r panel_user; IFS= read -r panel_password
        export MOON_PANEL_USER="${'$'}panel_user" MOON_PANEL_PASSWORD="${'$'}panel_password"
        python3 - <<'PY_MARZNESHIN_CERT'
        import base64, json, os, urllib.parse, urllib.request
        base = "http://127.0.0.1:8200"
        form = urllib.parse.urlencode({"username": os.environ["MOON_PANEL_USER"],
            "password": os.environ["MOON_PANEL_PASSWORD"]}).encode()
        token = json.load(urllib.request.urlopen(
            urllib.request.Request(base + "/api/admins/token", data=form), timeout=30))["access_token"]
        request = urllib.request.Request(base + "/api/nodes/settings",
            headers={"Authorization": "Bearer " + token})
        certificate = json.load(urllib.request.urlopen(request, timeout=30))["certificate"]
        if "BEGIN CERTIFICATE" not in certificate:
            raise RuntimeError("invalid Marznode certificate")
        print("MOON_CERTIFICATE_B64=" + base64.b64encode(certificate.encode()).decode())
        PY_MARZNESHIN_CERT
    """.trimIndent()

    private fun nodeInstallCommand(slot: Int, iface: String, tunnelIp: String, servicePort: Int) = """
        set -euo pipefail
        IFS= read -r certificate64
        install -d -m 700 /opt/marznode-$slot /var/lib/marznode-$slot
        printf '%s' "${'$'}certificate64" | base64 -d > /var/lib/marznode-$slot/client.cert
        chmod 600 /var/lib/marznode-$slot/client.cert
        curl -fsSL https://raw.githubusercontent.com/marzneshin/marznode/master/xray_config.json \
          -o /var/lib/marznode-$slot/xray_config.json
        cat > /opt/marznode-$slot/docker-compose.yml <<'COMPOSE'
        services:
          marznode:
            container_name: moonvpn-marznode-$slot
            image: dawsh/marznode:latest
            restart: always
            network_mode: host
            environment:
              SERVICE_ADDRESS: "$tunnelIp"
              SERVICE_PORT: "$servicePort"
              INSECURE: "True"
              XRAY_EXECUTABLE_PATH: "/usr/local/bin/xray"
              XRAY_ASSETS_PATH: "/usr/local/lib/xray"
              XRAY_CONFIG_PATH: "/var/lib/marznode/xray_config.json"
              SSL_CLIENT_CERT_FILE: "/var/lib/marznode/client.cert"
            volumes:
              - /var/lib/marznode-$slot:/var/lib/marznode
        COMPOSE
        cd /opt/marznode-$slot; docker compose up -d
        for attempt in ${'$'}(seq 1 90); do
          if docker inspect -f '{{.State.Running}}' moonvpn-marznode-$slot 2>/dev/null | grep -qx true &&
             ss -lntH | awk '{print ${'$'}4}' | grep -qx '$tunnelIp:$servicePort'; then
            exit 0
          fi
          sleep 2
        done
        docker logs moonvpn-marznode-$slot --tail=100 >&2 || true
        exit 1
    """.trimIndent()

    private fun registerCommand(name: String, tunnelIp: String, servicePort: Int) = """
        set -euo pipefail
        IFS= read -r panel_user; IFS= read -r panel_password
        export MOON_PANEL_USER="${'$'}panel_user" MOON_PANEL_PASSWORD="${'$'}panel_password"
        export MOON_NODE_NAME='$name'
        python3 - <<'PY_REGISTER_MARZNESHIN'
        import base64, json, os, secrets, time, urllib.parse, urllib.request
        base = "http://127.0.0.1:8200"
        form = urllib.parse.urlencode({"username": os.environ["MOON_PANEL_USER"],
            "password": os.environ["MOON_PANEL_PASSWORD"]}).encode()
        token = json.load(urllib.request.urlopen(
            urllib.request.Request(base + "/api/admins/token", data=form), timeout=30))["access_token"]
        headers = {"Authorization": "Bearer " + token, "Content-Type": "application/json"}
        def call(path, method="GET", payload=None, raw=False, authenticated=True):
            data = None if payload is None else json.dumps(payload).encode()
            request = urllib.request.Request(base + path, data=data, method=method,
                headers=headers if authenticated else {})
            with urllib.request.urlopen(request, timeout=30) as response:
                body = response.read()
                return body.decode() if raw else (json.loads(body) if body else None)
        for node in call("/api/nodes")["items"]:
            if node["name"] == os.environ["MOON_NODE_NAME"]:
                call("/api/nodes/" + str(node["id"]), "DELETE")
        node = call("/api/nodes", "POST", {"name": os.environ["MOON_NODE_NAME"],
            "address": "$tunnelIp", "port": $servicePort,
            "connection_backend": "grpcio", "usage_coefficient": 1})
        for _ in range(45):
            current = call("/api/nodes/" + str(node["id"]))
            if current.get("status") == "healthy" and current.get("inbound_ids"):
                break
            time.sleep(2)
        else:
            raise RuntimeError("Marzneshin did not report the Node and its inbound as healthy")
        service = call("/api/services", "POST", {"name": "MoonVPN Node verification " +
            secrets.token_hex(3), "inbound_ids": current["inbound_ids"]})
        username = "moonnodetest_" + secrets.token_hex(4)
        user = call("/api/users", "POST", {"username": username,
            "expire_strategy": "start_on_first_use", "usage_duration": 604800,
            "data_limit": 0, "service_ids": [service["id"]]})
        encoded = call("/sub/" + username + "/" + user["key"], raw=True, authenticated=False)
        decoded = base64.b64decode(encoded + "===").decode(errors="replace")
        if not any(x in decoded for x in ("vmess://", "vless://", "trojan://", "ss://")):
            raise RuntimeError("Node subscription contained no proxy link")
        call("/api/users/" + username, "DELETE")
        call("/api/services/" + str(service["id"]), "DELETE")
        print("MOON_NODE_ID=" + str(node["id"]))
        PY_REGISTER_MARZNESHIN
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
