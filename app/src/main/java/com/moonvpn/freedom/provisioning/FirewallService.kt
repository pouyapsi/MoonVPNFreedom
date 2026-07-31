package com.moonvpn.freedom.provisioning

import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.server.ServerConnectionInfo

data class FirewallResult(
    val success: Boolean,
    val manager: String?,
    val openedPorts: Set<Int>,
    val message: String
)

class FirewallService(
    private val executor: SshCommandExecutor = SshCommandExecutor()
) {
    suspend fun open(
        server: ServerConnectionInfo,
        choices: List<InboundChoice>
    ): FirewallResult {
        require(choices.isNotEmpty())
        choices.forEach { require(it.port in 1024..65535) }
        val rules = choices.flatMap { choice ->
            val protocols = buildList {
                if ("TCP" in choice.protocol.transport) add("tcp")
                if ("UDP" in choice.protocol.transport || "QUIC" in choice.protocol.transport) add("udp")
            }
            protocols.map { choice.port to it }
        }.distinct()
        val ufw = rules.joinToString("\n") { "ufw allow ${it.first}/${it.second}" }
        val firewalld = rules.joinToString("\n") {
            "firewall-cmd --permanent --add-port=${it.first}/${it.second}"
        }
        val nft = rules.joinToString("\n") {
            "nft add rule inet filter input ${it.second} dport ${it.first} accept"
        }
        val command = """
            set -eu
            if command -v ufw >/dev/null 2>&1; then
              $ufw
              ufw reload
              echo MANAGER=ufw
            elif command -v firewall-cmd >/dev/null 2>&1; then
              $firewalld
              firewall-cmd --reload
              echo MANAGER=firewalld
            elif command -v nft >/dev/null 2>&1; then
              $nft
              echo MANAGER=nftables
            else
              echo "No supported firewall manager found" >&2
              exit 20
            fi
        """.trimIndent()
        val result = executor.executeDetailed(server, command, timeoutSeconds = 120)
        val manager = result.stdout.lineSequence()
            .firstOrNull { it.startsWith("MANAGER=") }?.substringAfter('=')
        return FirewallResult(
            result.success, manager, if (result.success) rules.map { it.first }.toSet() else emptySet(),
            result.error ?: result.stderr.ifBlank { "Firewall rules applied." }
        )
    }
}
