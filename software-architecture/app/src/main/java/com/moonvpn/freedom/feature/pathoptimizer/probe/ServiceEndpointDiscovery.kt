package com.moonvpn.freedom.feature.pathoptimizer.probe

import com.moonvpn.freedom.data.model.ServerInfo
import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.feature.pathoptimizer.model.ProbeTarget
import org.json.JSONObject

class ServiceEndpointDiscovery(
    private val executor: SshCommandExecutor = SshCommandExecutor()
) {
    suspend fun discover(
        serverInfo: ServerInfo,
        main: ServerConnectionInfo
    ): List<ProbeTarget> {
        val savedTargets = discoverSavedInbounds(serverInfo)
        if (savedTargets.isNotEmpty()) return savedTargets

        val pasarguardTargets = discoverPasarguard(main)
        if (pasarguardTargets.isNotEmpty()) {
            return pasarguardTargets.map { it.copy(host = serverInfo.ip.trim()) }
        }
        return listOf(
            ProbeTarget(
                label = "Main SSH",
                host = serverInfo.ip.trim(),
                port = serverInfo.sshPort
            )
        )
    }

    private fun discoverSavedInbounds(serverInfo: ServerInfo): List<ProbeTarget> =
        serverInfo.installedInbounds.mapNotNull { value ->
            val protocol = value.substringBefore(':').trim()
            val port = value.substringAfterLast(':', "").trim().toIntOrNull()
                ?: return@mapNotNull null
            if (port !in 1..65535 || !isTcpCapable(protocol, protocol)) {
                return@mapNotNull null
            }
            ProbeTarget(
                label = protocol.ifBlank { "TCP inbound" },
                host = serverInfo.ip.trim(),
                port = port,
                protocol = protocol
            )
        }.distinctBy(ProbeTarget::port).take(8)

    private suspend fun discoverPasarguard(
        main: ServerConnectionInfo
    ): List<ProbeTarget> {
        val result = executor.executeDetailedAsRoot(
            server = main,
            command = """
                set -eu
                state=/var/lib/moonvpn/pasarguard-provisioning.json
                [ -s "${'$'}state" ] || exit 0
                printf 'MOON_PROVISIONING='
                cat "${'$'}state"
                printf '\n'
            """.trimIndent(),
            timeoutSeconds = 30
        )
        if (!result.success) return emptyList()
        val raw = result.stdout.lineSequence()
            .lastOrNull { it.startsWith("MOON_PROVISIONING=") }
            ?.substringAfter('=')
            ?: return emptyList()
        return runCatching {
            val array = JSONObject(raw).optJSONArray("inbounds") ?: return@runCatching emptyList()
            buildList {
                for (index in 0 until array.length()) {
                    val inbound = array.optJSONObject(index) ?: continue
                    val port = inbound.optInt("port")
                    val protocol = inbound.optString("protocol")
                    val transport = inbound.optString("transport")
                    if (port !in 1..65535 || !isTcpCapable(protocol, transport)) continue
                    add(
                        ProbeTarget(
                            label = inbound.optString("tag").ifBlank { protocol },
                            host = main.host,
                            port = port,
                            protocol = protocol
                        )
                    )
                }
            }.distinctBy(ProbeTarget::port).take(6)
        }.getOrDefault(emptyList())
    }

    private fun isTcpCapable(protocol: String, transport: String): Boolean {
        val normalizedProtocol = protocol.lowercase()
        val normalizedTransport = transport.lowercase()
        if (
            normalizedProtocol.contains("wireguard") ||
            normalizedProtocol.contains("hysteria") ||
            normalizedTransport == "udp"
        ) {
            return false
        }
        if (normalizedTransport.isBlank()) return true
        return listOf("tcp", "raw", "ws", "grpc", "xhttp", "httpupgrade")
            .any(normalizedTransport::contains)
    }
}
