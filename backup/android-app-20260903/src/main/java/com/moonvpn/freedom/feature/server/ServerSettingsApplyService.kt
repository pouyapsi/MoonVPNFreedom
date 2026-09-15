package com.moonvpn.freedom.feature.server

import com.moonvpn.freedom.data.model.ServerInfo
import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.installer.PanelType
import com.moonvpn.freedom.provisioning.TunnelProtocol

data class ServerSettingsApplyResult(
    val success: Boolean,
    val message: String,
    val installedInbounds: List<String> = emptyList()
)

/** Applies settings through the panel's supported server-side interface. */
class ServerSettingsApplyService(
    private val executor: SshCommandExecutor = SshCommandExecutor()
) {
    suspend fun apply(
        server: ServerInfo,
        newDomain: String,
        requestedInbounds: Set<TunnelProtocol>
    ): ServerSettingsApplyResult {
        val panel = runCatching { PanelType.valueOf(server.panelName) }.getOrNull()
            ?: return ServerSettingsApplyResult(false, "The installed panel type is unknown.")
        return when (panel) {
            PanelType.HIDDIFY -> applyHiddify(server, newDomain, requestedInbounds)
            else -> ServerSettingsApplyResult(
                false,
                "Safe server-side editing is not available for ${panel.name} yet. Nothing was changed in the app."
            )
        }
    }

    private suspend fun applyHiddify(
        server: ServerInfo,
        newDomain: String,
        requestedInbounds: Set<TunnelProtocol>
    ): ServerSettingsApplyResult {
        if (!DOMAIN_REGEX.matches(newDomain)) {
            return ServerSettingsApplyResult(false, "Enter a valid domain.")
        }
        val expectedDns = if (server.hasRelay && server.relayIp.isNotBlank()) {
            server.relayIp.trim()
        } else {
            server.ip.trim()
        }
        val settingNames = requestedInbounds.flatMap(::hiddifySettings).distinct()
        val settingCommands = settingNames.joinToString("\n") { key ->
            "hiddify-panel-cli set-setting --key $key --val True"
        }
        val settingKeyList = settingNames.joinToString(" ")
        val addDomain = if (newDomain.equals(server.domain, ignoreCase = true)) "" else {
            "hiddify-panel-cli add-domain --domain $newDomain --mode direct"
        }
        val command = """
            set -euo pipefail
            domain=$newDomain
            expected=$expectedDns
            resolved=${'$'}(getent ahostsv4 "${'$'}domain" | awk '{print ${'$'}1}' | sort -u || true)
            printf '%s\n' "${'$'}resolved" | grep -Fx "${'$'}expected" >/dev/null || {
              echo "MOON_ERROR=DNS for ${'$'}domain must point to ${'$'}expected before applying panel settings." >&2
              exit 42
            }
            if [ -f /opt/hiddify-manager/common/utils.sh ]; then
              base=/opt/hiddify-manager
            elif [ -f /opt/hiddify-config/common/utils.sh ]; then
              base=/opt/hiddify-config
            else
              echo 'MOON_ERROR=The official Hiddify command environment was not found.' >&2
              exit 43
            fi
            cd "${'$'}base"
            source "${'$'}base/common/utils.sh"
            backup=${'$'}(hiddify-panel-cli backup | tail -n 1 || true)
            [ -n "${'$'}backup" ] && printf 'MOON_BACKUP=%s\n' "${'$'}backup"
            $addDomain
            $settingCommands
            timeout 1200 bash "${'$'}base/apply_configs.sh"
            post_backup=${'$'}(hiddify-panel-cli backup | grep -E 'backup/.+\.json' | tail -n 1 || true)
            [ -n "${'$'}post_backup" ] && [ -f "${'$'}post_backup" ] || {
              echo 'MOON_ERROR=Hiddify applied configs but did not produce a verification snapshot.' >&2
              exit 45
            }
            jq -e --arg domain "${'$'}domain" \
              'any(.domains[]?; .domain == ${'$'}domain)' "${'$'}post_backup" >/dev/null || {
              echo 'MOON_ERROR=The new domain was not found in Hiddify after Apply Configs.' >&2
              exit 46
            }
            for key in $settingKeyList; do
              jq -e --arg key "${'$'}key" \
                'any(.hconfigs[]?; .key == ${'$'}key and (.value == true or .value == "true" or .value == "True"))' \
                "${'$'}post_backup" >/dev/null || {
                echo "MOON_ERROR=Hiddify did not enable the requested setting: ${'$'}key" >&2
                exit 47
              }
            done
            code=${'$'}(curl -sS --max-time 30 --resolve "${'$'}domain:443:127.0.0.1" \
              -o /dev/null -w '%{http_code}' "https://${'$'}domain/" || true)
            [ "${'$'}code" != 000 ] || {
              echo 'MOON_ERROR=Hiddify applied the settings, but the new HTTPS endpoint did not pass verification.' >&2
              exit 44
            }
            ss -lnt | grep -Eq ':(80|443)[[:space:]]'
            printf 'MOON_HTTPS_CODE=%s\n' "${'$'}code"
        """.trimIndent()
        val result = executor.executeDetailedAsRoot(
            server = server.toConnectionInfo(),
            command = command,
            timeoutSeconds = 1_260
        )
        if (!result.success) {
            val detail = (result.stderr + "\n" + result.stdout).lineSequence()
                .map(String::trim)
                .lastOrNull { it.startsWith("MOON_ERROR=") }
                ?.substringAfter('=')
                ?: result.error
                ?: result.stderr.takeLast(1_000).ifBlank { "Hiddify rejected the requested settings." }
            return ServerSettingsApplyResult(false, detail)
        }
        return ServerSettingsApplyResult(
            success = true,
            message = "Hiddify applied the domain and inbound settings and the HTTPS endpoint answered successfully.",
            installedInbounds = mergeInboundRecords(server.installedInbounds, requestedInbounds)
        )
    }

    private fun hiddifySettings(protocol: TunnelProtocol): List<String> = when (protocol) {
        TunnelProtocol.VLESS_REALITY -> listOf("vless_enable", "reality_enable", "tcp_enable")
        // VLESS WebSocket is currently free Marzban-only; do not expose it
        // as a Hiddify setting until that panel profile is implemented.
        TunnelProtocol.VLESS_WEBSOCKET -> emptyList()
        TunnelProtocol.VLESS_TLS -> listOf("vless_enable", "tcp_enable")
        TunnelProtocol.VLESS_XHTTP -> listOf("vless_enable", "xhttp_enable")
        TunnelProtocol.VLESS_GRPC -> listOf("vless_enable", "grpc_enable")
        TunnelProtocol.VMESS_WEBSOCKET -> listOf("vmess_enable", "ws_enable")
        TunnelProtocol.TROJAN_TLS -> listOf("trojan_enable", "tcp_enable")
        TunnelProtocol.SHADOWSOCKS_2022 -> listOf("shadowsocks2022_enable")
        TunnelProtocol.HYSTERIA2 -> listOf("hysteria_enable")
        TunnelProtocol.TUIC_V5 -> listOf("tuic_enable")
        TunnelProtocol.WIREGUARD, TunnelProtocol.OPENVPN -> emptyList()
    }

    private fun mergeInboundRecords(
        existing: List<String>,
        requested: Set<TunnelProtocol>
    ): List<String> {
        val byProtocol = existing.associateBy { it.substringBefore(':') }.toMutableMap()
        requested.forEach { protocol ->
            byProtocol.putIfAbsent(protocol.name, protocol.name)
        }
        return byProtocol.values.distinct()
    }

    private fun ServerInfo.toConnectionInfo() = ServerConnectionInfo(
        host = ip,
        username = sshUsername,
        password = sshPassword,
        port = sshPort
    )

    private companion object {
        val DOMAIN_REGEX = Regex("^(?=.{1,253}${'$'})([a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,63}${'$'}")
    }
}
