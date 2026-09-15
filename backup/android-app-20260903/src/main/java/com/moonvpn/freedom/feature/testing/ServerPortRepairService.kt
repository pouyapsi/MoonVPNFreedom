package com.moonvpn.freedom.feature.testing

import com.moonvpn.freedom.data.model.ServerInfo
import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.provisioning.TunnelProtocol

data class PortRepairResult(
    val success: Boolean,
    val message: String,
    val details: String = ""
)

class ServerPortRepairService(
    private val executor: SshCommandExecutor = SshCommandExecutor()
) {
    suspend fun openPanelAndInboundPorts(server: ServerInfo): PortRepairResult {
        val rules = buildRules(server)
        if (rules.isEmpty()) {
            return PortRepairResult(
                success = false,
                message = "No valid inbound or panel ports were found for this server."
            )
        }

        val result = executor.executeDetailedAsRoot(
            server = server.toConnectionInfo(),
            command = commandForRules(rules),
            timeoutSeconds = 240
        )
        val opened = result.stdout
            .lineSequence()
            .filter { it.startsWith("MOON_PORT_OPENED=") }
            .map { it.substringAfter('=') }
            .toList()

        return if (result.success && result.stdout.contains("MOON_PORT_REPAIR_COMPLETE")) {
            PortRepairResult(
                success = true,
                message = "Server OS firewall was updated for panel and inbound ports.",
                details = buildString {
                    if (opened.isNotEmpty()) {
                        append("Opened: ")
                        append(opened.joinToString(", "))
                    }
                    append("\nIf the cloud provider has a separate firewall/security group, allow the same ports there too.")
                }.trim()
            )
        } else {
            PortRepairResult(
                success = false,
                message = "Port repair could not finish on this server.",
                details = result.error ?: result.stderr.ifBlank { result.stdout }
            )
        }
    }

    private fun buildRules(server: ServerInfo): List<PortRule> {
        val rules = mutableListOf(
            PortRule(server.sshPort.coerceIn(1, 65535), "tcp"),
            PortRule(80, "tcp"),
            PortRule(443, "tcp")
        )
        server.installedInbounds.forEach { record ->
            val parsed = parseInboundRecord(record)
            if (parsed != null) rules += parsed
        }
        return rules
            .filter { it.port in 1..65535 && it.protocol in setOf("tcp", "udp") }
            .distinct()
            .sortedWith(compareBy<PortRule> { it.port }.thenBy { it.protocol })
    }

    private fun parseInboundRecord(record: String): List<PortRule>? {
        val protocolName = record.substringBefore(':').substringBefore(' ').trim()
        val tunnelProtocol = runCatching { TunnelProtocol.valueOf(protocolName) }.getOrNull()
        val port = parsePort(record) ?: return null
        val transports = when {
            tunnelProtocol != null -> buildList {
                if (tunnelProtocol.transport.contains("TCP", ignoreCase = true)) add("tcp")
                if (
                    tunnelProtocol.transport.contains("UDP", ignoreCase = true) ||
                    tunnelProtocol.transport.contains("QUIC", ignoreCase = true)
                ) add("udp")
            }
            record.contains("udp", ignoreCase = true) -> listOf("udp")
            else -> listOf("tcp")
        }
        return transports.ifEmpty { listOf("tcp") }.map { PortRule(port, it) }
    }

    private fun parsePort(record: String): Int? {
        val afterColon = record.substringAfter(':', missingDelimiterValue = "").trim()
        afterColon.toIntOrNull()?.let { return it }
        return Regex("""(?:^|[/:\s])(\d{1,5})(?!\d)""")
            .findAll(afterColon.ifBlank { record })
            .mapNotNull { it.groupValues.getOrNull(1)?.toIntOrNull() }
            .firstOrNull { it in 1..65535 }
    }

    private fun commandForRules(rules: List<PortRule>): String {
        val rulesText = rules.joinToString("\n") { "${it.port}|${it.protocol}" }
        return """
            set -eu
            moonvpn_ports_file=/tmp/moonvpn-port-repair.${'$'}${'$'}
            cat > "${'$'}moonvpn_ports_file" <<'MOONVPN_PORTS'
            $rulesText
            MOONVPN_PORTS
            while IFS='|' read -r port proto; do
              [ -n "${'$'}port" ] || continue
              case "${'$'}proto" in tcp|udp) ;; *) continue ;; esac
              case "${'$'}port" in *[!0-9]*|'') continue ;; esac
              if command -v ufw >/dev/null 2>&1; then
                ufw allow "${'$'}port/${'$'}proto" >/dev/null 2>&1 || true
                ufw reload >/dev/null 2>&1 || true
              fi
              if command -v firewall-cmd >/dev/null 2>&1; then
                firewall-cmd --permanent --add-port="${'$'}port/${'$'}proto" >/dev/null 2>&1 || true
                firewall-cmd --reload >/dev/null 2>&1 || true
              fi
              if command -v iptables >/dev/null 2>&1; then
                iptables -C INPUT -p "${'$'}proto" --dport "${'$'}port" -j ACCEPT >/dev/null 2>&1 ||
                  iptables -I INPUT -p "${'$'}proto" --dport "${'$'}port" -j ACCEPT >/dev/null 2>&1 || true
              fi
              echo "MOON_PORT_OPENED=${'$'}port/${'$'}proto"
            done < "${'$'}moonvpn_ports_file"
            rm -f "${'$'}moonvpn_ports_file"
            echo MOON_PORT_REPAIR_COMPLETE
        """.trimIndent()
    }

    private fun ServerInfo.toConnectionInfo() = ServerConnectionInfo(
        host = ip,
        port = sshPort,
        username = sshUsername,
        password = sshPassword,
        domain = domain,
        email = sslEmail,
        panelUsername = panelUsername,
        panelPassword = panelPassword,
        marzbanTelegramChatId = marzbanTelegramChatId,
        marzbanTelegramBotToken = marzbanTelegramBotToken
    )

    private data class PortRule(val port: Int, val protocol: String)
}
