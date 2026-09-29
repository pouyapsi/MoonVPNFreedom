package com.moonvpn.freedom.feature.server

import com.moonvpn.freedom.data.model.ServerInfo
import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.installer.PanelInstallerRegistry
import com.moonvpn.freedom.installer.PanelType
import com.moonvpn.freedom.provisioning.InboundChoice
import com.moonvpn.freedom.provisioning.PanelCapabilityMatrix
import com.moonvpn.freedom.provisioning.SecurePortAllocator
import com.moonvpn.freedom.provisioning.TunnelProtocol

data class ServerSettingsApplyResult(
    val success: Boolean,
    val message: String,
    val installedInbounds: List<String> = emptyList()
)

/** Applies settings through the panel's supported server-side interface. */
class ServerSettingsApplyService internal constructor(
    private val executor: SshCommandExecutor = SshCommandExecutor(),
    private val domainUpdater: PanelDomainUpdateService = PanelDomainUpdateService()
) {
    suspend fun apply(
        server: ServerInfo,
        newDomain: String,
        requestedInboundRecords: Set<String>
    ): ServerSettingsApplyResult {
        val panel = runCatching { PanelType.valueOf(server.panelName) }.getOrNull()
            ?: return ServerSettingsApplyResult(false, "The installed panel type is unknown.")
        val normalizedDomain = newDomain.trim().lowercase()
        if (!DOMAIN_REGEX.matches(normalizedDomain)) {
            return ServerSettingsApplyResult(false, "Enter a valid domain.")
        }
        val domainChanged = !normalizedDomain.equals(server.domain.trim(), ignoreCase = true)
        val inboundChanged = requestedInboundRecords != server.installedInbounds.toSet()
        if (domainChanged && inboundChanged) {
            return ServerSettingsApplyResult(
                false,
                "Change the domain first, then apply inbound changes in a separate operation. Nothing was changed."
            )
        }
        if (domainChanged) {
            return domainUpdater.apply(panel, server, normalizedDomain)
        }
        if (!inboundChanged) {
            return ServerSettingsApplyResult(
                true,
                "No server-side domain or inbound change was required.",
                server.installedInbounds
            )
        }
        return when (panel) {
            PanelType.HIDDIFY -> applyHiddify(
                server,
                normalizedDomain,
                requestedInboundRecords.toProtocols()
            )
            PanelType.MARZBAN,
            PanelType.PASARGUARD,
            PanelType.THREE_X_UI -> applyManagedPanel(
                panel = panel,
                server = server,
                newDomain = normalizedDomain,
                requestedInboundRecords = requestedInboundRecords
            )
            else -> ServerSettingsApplyResult(
                false,
                "Safe server-side editing is not available for ${panel.name} yet. Nothing was changed in the app."
            )
        }
    }

    private suspend fun applyManagedPanel(
        panel: PanelType,
        server: ServerInfo,
        newDomain: String,
        requestedInboundRecords: Set<String>
    ): ServerSettingsApplyResult {
        val requestedInbounds = runCatching {
            requestedInboundRecords.toInboundChoices(panel)
        }.getOrElse { error ->
            return ServerSettingsApplyResult(
                success = false,
                message = error.message ?: "The selected inbound list is invalid."
            )
        }
        if (requestedInbounds.isEmpty()) {
            return ServerSettingsApplyResult(false, "Select at least one inbound.")
        }
        if (panel == PanelType.THREE_X_UI) {
            return ThreeXUiSettingsUpdater().apply(
                server.toConnectionInfo().copy(domain = newDomain), requestedInbounds
            )
        }
        val adapter = PanelInstallerRegistry.adapterFor(panel)
            ?: return ServerSettingsApplyResult(false, "The selected panel adapter is not available.")
        val connection = server.toConnectionInfo().copy(domain = newDomain)
        val backup = runCatching { adapter.createBackup(connection) }.getOrElse { error ->
            return ServerSettingsApplyResult(
                success = false,
                message = error.message ?: "A server backup could not be created, so no settings were changed."
            )
        }
        val result = adapter.install(
            server = connection,
            requestedInbounds = requestedInbounds
        )
        if (!result.success) {
            val rollback = runCatching { adapter.rollback(connection, backup) }.getOrElse { error ->
                com.moonvpn.freedom.installer.PanelOperationResult(
                    success = false,
                    message = error.message ?: "Rollback failed."
                )
            }
            val failure = result.details.trim().takeIf(String::isNotBlank)
                ?.lineSequence()
                ?.map(String::trim)
                ?.filter(String::isNotBlank)
                ?.toList()
                ?.takeLast(10)
                ?.joinToString("\n")
                ?: result.message
            val rollbackNote = if (rollback.success) {
                "The previous panel configuration was restored."
            } else {
                "Automatic rollback also failed: ${rollback.message}"
            }
            return ServerSettingsApplyResult(
                success = false,
                message = "$failure\n$rollbackNote"
            )
        }
        val verifiedInbounds = result.deliveryEvidence
            ?.inbounds
            ?.takeIf { it.isNotEmpty() }
            ?: requestedInbounds
        return ServerSettingsApplyResult(
            success = true,
            message = "${panel.name} inbound settings were applied and verified.",
            installedInbounds = verifiedInbounds.toRecords()
        )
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
        port = sshPort,
        domain = domain,
        email = sslEmail,
        panelUsername = panelUsername,
        panelPassword = panelPassword,
        marzbanTelegramChatId = marzbanTelegramChatId,
        marzbanTelegramBotToken = marzbanTelegramBotToken,
        directDomain = directDomain,
        hasRelay = hasRelay
    )

    private fun Set<String>.toProtocols(): Set<TunnelProtocol> =
        mapNotNull { record ->
            runCatching { TunnelProtocol.valueOf(record.substringBefore(':')) }
                .getOrNull()
        }.toSet()

    private fun Set<String>.toInboundChoices(panel: PanelType): List<InboundChoice> {
        val supported = PanelCapabilityMatrix.forPanel(panel).protocols +
            if (panel == PanelType.MARZBAN) setOf(TunnelProtocol.VLESS_WEBSOCKET) else emptySet()
        val reservedPorts = mapNotNull {
            it.substringAfter(':', "").toIntOrNull()
        }.toMutableSet()
        val seenPorts = mutableSetOf<Int>()
        val seenProtocols = mutableSetOf<TunnelProtocol>()
        return mapNotNull { record ->
            val protocol = runCatching {
                TunnelProtocol.valueOf(record.substringBefore(':'))
            }.getOrNull() ?: return@mapNotNull null
            require(seenProtocols.add(protocol)) {
                "${protocol.title} can only be selected once."
            }
            require(protocol in supported) {
                "${panel.name} does not support ${protocol.title}."
            }
            val explicitPort = record.substringAfter(':', "").toIntOrNull()
            val port = explicitPort
                ?: SecurePortAllocator.allocate(1, reservedPorts + seenPorts).single()
            require(port in 1024..65535) {
                "${protocol.title} must use a port between 1024 and 65535."
            }
            require(seenPorts.add(port)) {
                "Every inbound must use a unique port."
            }
            reservedPorts += port
            InboundChoice(protocol, port)
        }
    }

    private fun List<InboundChoice>.toRecords(): List<String> =
        map { "${it.protocol.name}:${it.port}" }.distinct()

    private companion object {
        val DOMAIN_REGEX = Regex("^(?=.{1,253}${'$'})([a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,63}${'$'}")
    }
}
