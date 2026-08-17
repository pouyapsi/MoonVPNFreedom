package com.moonvpn.freedom.feature.nodes

import android.util.Base64
import com.moonvpn.freedom.data.model.PanelNodeInfo
import com.moonvpn.freedom.data.model.ServerInfo
import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.server.ServerConnectionInfo

/** Installs and registers the official Marzban-node using Marzban's current REST API. */
class MarzbanNodeManager(
    private val executor: SshCommandExecutor = SshCommandExecutor()
) : PanelNodeManager {
    override fun supports(panelName: String): Boolean =
        panelName.contains("marzban", ignoreCase = true) &&
            !panelName.contains("marzneshin", ignoreCase = true)

    override suspend fun addNode(
        panelServer: ServerInfo,
        input: NodeSetupInput
    ): PanelNodeResult {
        val validation = NodeSetupValidator.errors(input)
        if (validation.isNotEmpty()) return PanelNodeResult(false, validation.joinToString("\n"))
        if (panelServer.panelUsername.isBlank() || panelServer.panelPassword.isBlank()) {
            return PanelNodeResult(false, "Marzban panel credentials are missing from the saved server.")
        }

        val servicePort = input.servicePort.toInt()
        val apiPort = input.apiPort.toInt()
        val registration = executor.executeDetailedAsRoot(
            server = panelServer.connection(),
            command = registrationCommand(
                nodeName = input.name.trim(),
                nodeAddress = input.address.trim(),
                servicePort = servicePort,
                apiPort = apiPort
            ),
            standardInput = "${panelServer.panelUsername}\n${panelServer.panelPassword}\n",
            timeoutSeconds = 120
        )
        if (!registration.success) {
            return PanelNodeResult(
                false,
                "Marzban rejected the Node registration.",
                registration.error ?: registration.stderr.takeLast(4_000)
            )
        }
        val nodeId = marker(registration.stdout, "MOON_NODE_ID=")
            ?: return PanelNodeResult(false, "Marzban returned no Node ID.")
        val certificate64 = marker(registration.stdout, "MOON_NODE_CERT_B64=")
            ?: return PanelNodeResult(false, "Marzban returned no Node client certificate.")
        val managedPorts = marker(registration.stdout, "MOON_NODE_INBOUND_PORTS=").orEmpty()
        val certificate = runCatching {
            Base64.decode(certificate64, Base64.DEFAULT).toString(Charsets.UTF_8)
        }.getOrNull()?.takeIf { it.contains("BEGIN CERTIFICATE") }
            ?: return PanelNodeResult(false, "Marzban returned an invalid Node certificate.")

        val nodeConnection = ServerConnectionInfo(
            host = input.address.trim(),
            port = input.sshPort.toInt(),
            username = input.sshUsername.trim(),
            password = input.sshPassword
        )
        val installation = executor.executeDetailedAsRoot(
            server = nodeConnection,
            command = installCommand(servicePort, apiPort, managedPorts),
            standardInput = Base64.encodeToString(
                certificate.toByteArray(Charsets.UTF_8), Base64.NO_WRAP
            ) + "\n",
            timeoutSeconds = 1_200
        )
        if (!installation.success) {
            return PanelNodeResult(
                false,
                "Official Marzban-node installation failed. The completed panel registration was kept for retry.",
                installation.error ?: installation.stderr.takeLast(4_000)
            )
        }

        val verification = executor.executeDetailedAsRoot(
            server = panelServer.connection(),
            command = verificationCommand(nodeId),
            standardInput = "${panelServer.panelUsername}\n${panelServer.panelPassword}\n",
            timeoutSeconds = 120
        )
        if (!verification.success) {
            return PanelNodeResult(
                false,
                "Marzban-node is running, but the panel did not report it as connected yet.",
                verification.error ?: verification.stderr.takeLast(4_000)
            )
        }

        return PanelNodeResult(
            success = true,
            message = "Marzban-node was installed, connected, synchronized and verified.",
            node = PanelNodeInfo(
                id = nodeId,
                name = input.name.trim(),
                address = input.address.trim(),
                sshUsername = input.sshUsername.trim(),
                sshPassword = input.sshPassword,
                sshPort = input.sshPort.toInt(),
                servicePort = servicePort,
                apiPort = apiPort,
                coreConfigId = 1,
                status = "connected"
            )
        )
    }

    private fun ServerInfo.connection() = ServerConnectionInfo(
        host = ip,
        port = sshPort,
        username = sshUsername,
        password = sshPassword,
        domain = domain,
        panelUsername = panelUsername,
        panelPassword = panelPassword
    )

    private fun registrationCommand(
        nodeName: String,
        nodeAddress: String,
        servicePort: Int,
        apiPort: Int
    ) = """
        set -euo pipefail
        IFS= read -r panel_user
        IFS= read -r panel_password
        export MOON_PANEL_USER="${'$'}panel_user" MOON_PANEL_PASSWORD="${'$'}panel_password"
        export MOON_NODE_NAME='$nodeName' MOON_NODE_ADDRESS='$nodeAddress'
        export MOON_NODE_SERVICE_PORT='$servicePort' MOON_NODE_API_PORT='$apiPort'
        python3 - <<'PY_MARZBAN_NODE'
        import base64, json, os, urllib.parse, urllib.request, urllib.error
        base = "http://127.0.0.1:8000"
        form = urllib.parse.urlencode({
            "username": os.environ["MOON_PANEL_USER"],
            "password": os.environ["MOON_PANEL_PASSWORD"]
        }).encode()
        token = json.load(urllib.request.urlopen(
            urllib.request.Request(base + "/api/admin/token", data=form), timeout=30
        ))["access_token"]
        def call(path, method="GET", payload=None):
            data = None if payload is None else json.dumps(payload).encode()
            request = urllib.request.Request(base + path, data=data, method=method, headers={
                "Authorization": "Bearer " + token, "Content-Type": "application/json"
            })
            with urllib.request.urlopen(request, timeout=30) as response:
                return json.load(response)
        nodes = call("/api/nodes")
        for node in nodes:
            if node.get("name") == os.environ["MOON_NODE_NAME"] or \
                    node.get("address") == os.environ["MOON_NODE_ADDRESS"]:
                call("/api/node/" + str(node["id"]), "DELETE")
        node = call("/api/node", "POST", {
            "name": os.environ["MOON_NODE_NAME"],
            "address": os.environ["MOON_NODE_ADDRESS"],
            "port": int(os.environ["MOON_NODE_SERVICE_PORT"]),
            "api_port": int(os.environ["MOON_NODE_API_PORT"]),
            "usage_coefficient": 1,
            "add_as_new_host": True
        })
        settings = call("/api/node/settings")
        certificate = settings.get("certificate") or ""
        if "BEGIN CERTIFICATE" not in certificate:
            raise RuntimeError("Marzban returned no client certificate")
        ports = []
        try:
            state = json.load(open("/var/lib/moonvpn/marzban-provisioning.json", encoding="utf-8"))
            items = state.get("inbounds") or ([state] if "port" in state else [])
            ports = [str(item["port"]) for item in items]
        except (FileNotFoundError, KeyError, ValueError, TypeError):
            pass
        print("MOON_NODE_ID=" + str(node["id"]))
        print("MOON_NODE_CERT_B64=" + base64.b64encode(certificate.encode()).decode())
        print("MOON_NODE_INBOUND_PORTS=" + ",".join(ports))
        PY_MARZBAN_NODE
    """.trimIndent()

    private fun installCommand(servicePort: Int, apiPort: Int, managedPorts: String) = """
        set -euo pipefail
        IFS= read -r certificate64
        install -d -m 700 /var/lib/marzban-node /var/lib/moonvpn
        printf '%s' "${'$'}certificate64" | base64 -d > /var/lib/moonvpn/marzban-client-cert.pem
        chmod 600 /var/lib/moonvpn/marzban-client-cert.pem
        if [ -d /opt/marzban-node ] && [ ! -f /opt/marzban-node/docker-compose.yml ]; then
          test -z "${'$'}(find /opt/marzban-node -mindepth 1 -maxdepth 1 -print -quit)"
          rmdir /opt/marzban-node
        fi
        if [ ! -f /opt/marzban-node/docker-compose.yml ]; then
          command -v marzban-node >/dev/null ||
            bash -c "${'$'}(curl -fsSL https://github.com/Gozargah/Marzban-scripts/raw/master/marzban-node.sh)" @ install-script
          setsid bash -c '{ cat /var/lib/moonvpn/marzban-client-cert.pem; printf "\ny\n$servicePort\n$apiPort\n"; } | marzban-node install' \
            > /var/log/moonvpn-marzban-node-install.log 2>&1 < /dev/null &
          installer_pid=${'$'}!
          for attempt in ${'$'}(seq 1 180); do
            if [ -f /opt/marzban-node/docker-compose.yml ] &&
               docker inspect -f '{{.State.Running}}' marzban-node 2>/dev/null | grep -qx true; then
              kill -TERM -- -"${'$'}installer_pid" 2>/dev/null || true
              break
            fi
            if ! kill -0 "${'$'}installer_pid" 2>/dev/null; then
              wait "${'$'}installer_pid"
              exit ${'$'}?
            fi
            sleep 5
          done
        else
          marzban-node up
        fi
        test "${'$'}(docker inspect -f '{{.State.Running}}' marzban-node)" = true
        for port in $servicePort $apiPort; do
          ss -lntH | awk '{print ${'$'}4}' | grep -Eq "(^|:)${'$'}port${'$'}"
        done
        IFS=',' read -ra inbound_ports <<< '$managedPorts'
        for port in "${'$'}{inbound_ports[@]}"; do
          [ -n "${'$'}port" ] || continue
          if command -v ufw >/dev/null 2>&1; then
            ufw allow "${'$'}port/tcp" comment 'MoonVPN Marzban-node inbound' >/dev/null
            ufw allow "${'$'}port/udp" comment 'MoonVPN Marzban-node inbound' >/dev/null
          fi
        done
        if command -v ufw >/dev/null 2>&1; then
          ufw allow '$servicePort/tcp' comment 'MoonVPN Marzban-node service' >/dev/null
          ufw allow '$apiPort/tcp' comment 'MoonVPN Marzban-node API' >/dev/null
        fi
    """.trimIndent()

    private fun verificationCommand(nodeId: String) = """
        set -euo pipefail
        IFS= read -r panel_user
        IFS= read -r panel_password
        export MOON_PANEL_USER="${'$'}panel_user" MOON_PANEL_PASSWORD="${'$'}panel_password"
        python3 - <<'PY_VERIFY_MARZBAN_NODE'
        import json, os, time, urllib.parse, urllib.request
        base = "http://127.0.0.1:8000"
        form = urllib.parse.urlencode({"username": os.environ["MOON_PANEL_USER"],
            "password": os.environ["MOON_PANEL_PASSWORD"]}).encode()
        token = json.load(urllib.request.urlopen(
            urllib.request.Request(base + "/api/admin/token", data=form), timeout=30
        ))["access_token"]
        for _ in range(30):
            request = urllib.request.Request(base + "/api/node/$nodeId",
                headers={"Authorization": "Bearer " + token})
            node = json.load(urllib.request.urlopen(request, timeout=30))
            if node.get("status") == "connected":
                print("MOON_NODE_CONNECTED=1")
                break
            time.sleep(2)
        else:
            raise RuntimeError("Marzban did not report the Node as connected")
        PY_VERIFY_MARZBAN_NODE
    """.trimIndent()

    private fun marker(output: String, prefix: String): String? = output.lineSequence()
        .map(String::trim)
        .lastOrNull { it.startsWith(prefix) }
        ?.substringAfter(prefix)
        ?.takeIf(String::isNotBlank)
}
