package com.moonvpn.freedom.feature.nodes

import android.util.Base64
import com.moonvpn.freedom.data.model.PanelNodeInfo
import com.moonvpn.freedom.data.model.ServerInfo
import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import java.nio.charset.StandardCharsets
import java.util.UUID

/** Adds a remote PasarGuard Node without changing the existing panel installation. */
class PasarguardNodeManager(
    private val executor: SshCommandExecutor = SshCommandExecutor()
) : PanelNodeManager {

    override fun supports(panelName: String): Boolean =
        panelName.trim().lowercase().contains("pasarguard")

    override suspend fun addNode(
        panelServer: ServerInfo,
        input: NodeSetupInput
    ): PanelNodeResult {
        val errors = NodeSetupValidator.errors(input)
        if (errors.isNotEmpty()) return PanelNodeResult(false, errors.joinToString("\n"))
        if (!supports(panelServer.panelName)) {
            return PanelNodeResult(false, "The selected server does not use PasarGuard.")
        }
        if (panelServer.panelUsername.isBlank() || panelServer.panelPassword.isBlank()) {
            return PanelNodeResult(false, "PasarGuard administrator credentials are required.")
        }

        val name = input.name.trim()
        val address = input.address.trim().lowercase()
        val sshPort = input.sshPort.toInt()
        val servicePort = input.servicePort.toInt()
        val apiPort = input.apiPort.toInt()
        val coreConfigId = input.coreConfigId.toInt()
        val generatedKey = UUID.randomUUID().toString()
        val nodeServer = ServerConnectionInfo(
            host = address,
            port = sshPort,
            username = input.sshUsername.trim(),
            password = input.sshPassword
        )

        val install = executor.executeDetailedAsRoot(
            server = nodeServer,
            command = installCommand(address, generatedKey, servicePort, apiPort),
            timeoutSeconds = 600
        )
        if (!install.success) {
            return PanelNodeResult(
                false,
                "PasarGuard Node installation failed.",
                install.error ?: install.stderr.takeLast(4_000)
            )
        }
        val apiKey = marker(install.stdout, "MOON_NODE_API_KEY=")
            ?: return PanelNodeResult(false, "The Node did not return its API key.")
        val certificate = marker(install.stdout, "MOON_NODE_CERT_B64=")
            ?.let(::decode)
            ?: return PanelNodeResult(false, "The Node did not return its public certificate.")
        val effectiveServicePort = marker(install.stdout, "MOON_NODE_SERVICE_PORT=")
            ?.toIntOrNull() ?: servicePort
        val effectiveApiPort = marker(install.stdout, "MOON_NODE_API_PORT=")
            ?.toIntOrNull() ?: apiPort

        val registration = executor.executeDetailedAsRoot(
            server = ServerConnectionInfo(
                host = panelServer.ip.trim(),
                port = panelServer.sshPort,
                username = panelServer.sshUsername,
                password = panelServer.sshPassword,
                domain = panelServer.domain.takeIf(String::isNotBlank),
                panelUsername = panelServer.panelUsername,
                panelPassword = panelServer.panelPassword
            ),
            command = registrationCommand(
                panelUsername = panelServer.panelUsername,
                panelPassword = panelServer.panelPassword,
                nodeName = name,
                address = address,
                servicePort = effectiveServicePort,
                apiPort = effectiveApiPort,
                coreConfigId = coreConfigId,
                apiKey = apiKey,
                certificate = certificate
            ),
            timeoutSeconds = 120
        )
        if (!registration.success) {
            return PanelNodeResult(
                false,
                "The Node was installed, but PasarGuard registration failed. Retry to resume safely.",
                registration.error ?: registration.stderr.takeLast(4_000)
            )
        }
        val remoteId = marker(registration.stdout, "MOON_PANEL_NODE_ID=")
            ?: UUID.randomUUID().toString()
        val status = marker(registration.stdout, "MOON_PANEL_NODE_STATUS=") ?: "registered"
        val node = PanelNodeInfo(
            id = remoteId,
            name = name,
            address = address,
            sshUsername = input.sshUsername.trim(),
            sshPassword = input.sshPassword,
            sshPort = sshPort,
            servicePort = effectiveServicePort,
            apiPort = effectiveApiPort,
            coreConfigId = coreConfigId,
            status = status
        )
        return PanelNodeResult(
            true,
            "PasarGuard Node was installed, registered and checked.",
            "Node status: $status",
            node
        )
    }

    private fun installCommand(
        address: String,
        generatedKey: String,
        servicePort: Int,
        apiPort: Int
    ): String = """
        set -euo pipefail
        address='$address'
        generated_key='$generatedKey'
        service_port='$servicePort'
        api_port='$apiPort'
        mkdir -p /var/lib/moonvpn
        chmod 700 /var/lib/moonvpn

        if [ -s /opt/pg-node/.env ] && [ -s /var/lib/pg-node/certs/ssl_cert.pem ]; then
          api_key=${'$'}(sed -n 's/^[[:space:]]*API_KEY[[:space:]]*=[[:space:]]*//p' /opt/pg-node/.env | tr -d ' "' | head -n1)
          test -n "${'$'}api_key"
          systemctl restart pg-node-service 2>/dev/null || (cd /opt/pg-node && docker compose up -d)
        else
          api_key="${'$'}generated_key"
          curl -fsSL https://raw.githubusercontent.com/PasarGuard/scripts/main/pg-node.sh \
            -o /tmp/moon-pg-node.sh
          chmod 700 /tmp/moon-pg-node.sh
          bash /tmp/moon-pg-node.sh install -y --override \
            --api-key "${'$'}api_key" --use-rest \
            --service-port "${'$'}service_port" --api-port "${'$'}api_port" \
            --self-signed --san-entries "${'$'}address" --install-service
          rm -f /tmp/moon-pg-node.sh
        fi

        actual_service_port=${'$'}(sed -n 's/^[[:space:]]*SERVICE_PORT[[:space:]]*=[[:space:]]*//p' /opt/pg-node/.env | tr -d ' "' | head -n1)
        actual_api_port=${'$'}(sed -n 's/^[[:space:]]*API_PORT[[:space:]]*=[[:space:]]*//p' /opt/pg-node/.env | tr -d ' "' | head -n1)
        actual_service_port=${'$'}{actual_service_port:-${'$'}service_port}
        actual_api_port=${'$'}{actual_api_port:-${'$'}api_port}
        case "${'$'}actual_service_port:${'$'}actual_api_port" in
          *[!0-9:]*|:|*:|:*) echo 'Invalid Node ports in /opt/pg-node/.env' >&2; exit 41 ;;
        esac

        if command -v ufw >/dev/null 2>&1 && ufw status 2>/dev/null | grep -q '^Status: active'; then
          ufw allow "${'$'}actual_service_port/tcp" comment 'MoonVPN PasarGuard Node service'
          ufw allow "${'$'}actual_api_port/tcp" comment 'MoonVPN PasarGuard Node API'
        fi
        if command -v firewall-cmd >/dev/null 2>&1 && firewall-cmd --state >/dev/null 2>&1; then
          firewall-cmd --permanent --add-port="${'$'}actual_service_port/tcp"
          firewall-cmd --permanent --add-port="${'$'}actual_api_port/tcp"
          firewall-cmd --reload
        fi
        ss -lnt | awk '{print ${'$'}4}' | grep -Eq "(^|:)${'$'}actual_service_port${'$'}"
        ss -lnt | awk '{print ${'$'}4}' | grep -Eq "(^|:)${'$'}actual_api_port${'$'}"
        test -s /var/lib/pg-node/certs/ssl_cert.pem
        printf 'MOON_NODE_API_KEY=%s\n' "${'$'}api_key"
        printf 'MOON_NODE_SERVICE_PORT=%s\n' "${'$'}actual_service_port"
        printf 'MOON_NODE_API_PORT=%s\n' "${'$'}actual_api_port"
        printf 'MOON_NODE_CERT_B64='
        base64 /var/lib/pg-node/certs/ssl_cert.pem | tr -d '\n'
        printf '\n'
    """.trimIndent()

    private fun registrationCommand(
        panelUsername: String,
        panelPassword: String,
        nodeName: String,
        address: String,
        servicePort: Int,
        apiPort: Int,
        coreConfigId: Int,
        apiKey: String,
        certificate: String
    ): String {
        val values = listOf(
            panelUsername, panelPassword, nodeName, address, apiKey, certificate
        ).map(::encode)
        return """
            set -euo pipefail
            python3 - '${values[0]}' '${values[1]}' '${values[2]}' '${values[3]}' \
              '$servicePort' '$apiPort' '$coreConfigId' '${values[4]}' '${values[5]}' <<'PY_MOON_NODE'
            import base64, json, socket, sys, time, urllib.error, urllib.parse, urllib.request

            dec = lambda value: base64.b64decode(value).decode('utf-8')
            username, password, name, address = map(dec, sys.argv[1:5])
            service_port, api_port, core_id = map(int, sys.argv[5:8])
            api_key, certificate = map(dec, sys.argv[8:10])
            base = 'http://127.0.0.1:8100'

            def request(path, data=None, token=None, form=False, method=None):
                headers = {}
                body = None
                if data is not None:
                    if form:
                        body = urllib.parse.urlencode(data).encode()
                        headers['Content-Type'] = 'application/x-www-form-urlencoded'
                    else:
                        body = json.dumps(data).encode()
                        headers['Content-Type'] = 'application/json'
                if token:
                    headers['Authorization'] = 'Bearer ' + token
                req = urllib.request.Request(base + path, data=body, headers=headers,
                                             method=method or ('POST' if body is not None else 'GET'))
                with urllib.request.urlopen(req, timeout=20) as response:
                    raw = response.read()
                    return json.loads(raw) if raw else {}

            token = request('/api/admin/token', {'username': username, 'password': password},
                            form=True)['access_token']
            request('/api/core/' + str(core_id), token=token)
            for port in (service_port, api_port):
                with socket.create_connection((address, port), timeout=8):
                    pass

            response = request('/api/nodes?limit=100', token=token)
            nodes = response.get('nodes', response if isinstance(response, list) else [])
            node = next((item for item in nodes if item.get('name') == name or
                         (item.get('address') == address and int(item.get('api_port', 0)) == api_port)), None)
            if node is None:
                payload = {
                    'name': name, 'address': address, 'port': service_port,
                    'api_port': api_port, 'usage_coefficient': 1.0,
                    'connection_type': 'rest', 'server_ca': certificate,
                    'keep_alive': 60, 'core_config_id': core_id, 'api_key': api_key,
                    'data_limit': 0, 'data_limit_reset_strategy': 'no_reset',
                    'reset_time': -1, 'default_timeout': 10, 'internal_timeout': 15,
                    'proxy_url': ''
                }
                request('/api/node', payload, token=token)

            deadline = time.time() + 60
            status = 'registered'
            while time.time() < deadline:
                response = request('/api/nodes?limit=100', token=token)
                nodes = response.get('nodes', response if isinstance(response, list) else [])
                node = next((item for item in nodes if item.get('name') == name or
                             (item.get('address') == address and int(item.get('api_port', 0)) == api_port)), None)
                if node:
                    status = str(node.get('status') or ('connected' if node.get('is_connected') else 'registered'))
                    if status.lower() in ('connected', 'healthy', 'online'):
                        break
                time.sleep(3)
            if node is None:
                raise RuntimeError('PasarGuard did not retain the new Node')
            print('MOON_PANEL_NODE_ID=' + str(node.get('id') or node.get('uuid') or name))
            print('MOON_PANEL_NODE_STATUS=' + status)
            PY_MOON_NODE
        """.trimIndent()
    }

    private fun marker(output: String, prefix: String): String? =
        output.lineSequence().lastOrNull { it.startsWith(prefix) }
            ?.substringAfter(prefix)?.trim()?.takeIf(String::isNotBlank)

    private fun encode(value: String): String = Base64.encodeToString(
        value.toByteArray(StandardCharsets.UTF_8),
        Base64.NO_WRAP
    )

    private fun decode(value: String): String = String(
        Base64.decode(value, Base64.NO_WRAP),
        StandardCharsets.UTF_8
    )
}
