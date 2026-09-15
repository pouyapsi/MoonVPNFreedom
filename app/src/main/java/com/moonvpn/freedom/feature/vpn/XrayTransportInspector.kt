package com.moonvpn.freedom.feature.vpn

import com.moonvpn.freedom.data.model.ServerInfo
import org.json.JSONObject
import java.net.InetAddress

enum class VpnRouteKind { DIRECT, RELAY, UNKNOWN }

data class XrayTransportDescriptor(
    val protocol: String,
    val transport: String,
    val security: String,
    val endpoint: String
) {
    val signature: String get() = "$protocol / $transport / $security"
    val supportsClientMux: Boolean get() =
        protocol in setOf("vless", "vmess", "trojan", "shadowsocks") &&
            transport !in setOf("grpc", "xhttp", "mkcp", "hysteria")
}

object XrayTransportInspector {
    fun inspect(candidate: XrayCandidate): XrayTransportDescriptor {
        val root = JSONObject(candidate.xrayJson)
        val outbounds = root.optJSONArray("outbounds")
        val selected = (0 until (outbounds?.length() ?: 0)).asSequence()
            .mapNotNull { outbounds?.optJSONObject(it) }
            .firstOrNull { it.optString("tag") == candidate.outboundTag }
            ?: error("Selected outbound is missing.")
        val protocol = selected.optString("protocol").lowercase().ifBlank { "unknown" }
        val stream = selected.optJSONObject("streamSettings") ?: JSONObject()
        val rawTransport = sequenceOf(stream.optString("method"), stream.optString("network"))
            .firstOrNull { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
            ?: "tcp"
        val transport = when (rawTransport.lowercase()) {
            "", "tcp" -> "raw"
            "ws" -> "websocket"
            "httpupgrade" -> "httpupgrade"
            else -> rawTransport.lowercase()
        }
        val security = stream.optString("security").lowercase().ifBlank { "none" }
        val settings = selected.optJSONObject("settings") ?: JSONObject()
        val endpoint = when (protocol) {
            "vless", "vmess" -> settings.optJSONArray("vnext")?.optJSONObject(0)
                ?.optString("address").orEmpty()
            else -> settings.optJSONArray("servers")?.optJSONObject(0)
                ?.optString("address").orEmpty()
        }
        return XrayTransportDescriptor(protocol, transport, security, endpoint)
    }

    fun route(
        candidate: XrayCandidate,
        server: ServerInfo,
        observedExitIp: String? = null
    ): VpnRouteKind {
        val observed = normalized(observedExitIp)
        if (observed != null && observed == normalized(server.relayIp)) return VpnRouteKind.RELAY
        if (observed != null && observed == normalized(server.ip)) return VpnRouteKind.DIRECT
        val endpoint = runCatching { inspect(candidate).endpoint }.getOrDefault("")
        if (endpoint.isBlank()) return VpnRouteKind.UNKNOWN
        val addresses = buildSet {
            add(endpoint.lowercase())
            runCatching { InetAddress.getAllByName(endpoint) }.getOrDefault(emptyArray())
                .mapNotNullTo(this) { it.hostAddress?.lowercase() }
        }
        if (server.relayIp.isNotBlank() && server.relayIp.lowercase() in addresses) {
            return VpnRouteKind.RELAY
        }
        if (server.ip.lowercase() in addresses ||
            server.directDomain.isNotBlank() && endpoint.equals(server.directDomain, true)) {
            return VpnRouteKind.DIRECT
        }
        return VpnRouteKind.UNKNOWN
    }

    private fun normalized(value: String?): String? = value?.takeIf(String::isNotBlank)?.let {
        runCatching { InetAddress.getByName(it).hostAddress?.lowercase() }.getOrNull()
    }
}
