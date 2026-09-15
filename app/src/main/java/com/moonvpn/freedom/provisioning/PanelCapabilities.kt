package com.moonvpn.freedom.provisioning

import com.moonvpn.freedom.installer.PanelType

enum class TunnelProtocol(val title: String, val transport: String, val needsTls: Boolean) {
    VLESS_REALITY("VLESS + Reality", "TCP", false),
    VLESS_WEBSOCKET("VLESS + WebSocket", "TCP", true),
    VLESS_TLS("VLESS + TLS", "TCP", true),
    VLESS_XHTTP("VLESS + XHTTP", "TCP", true),
    VLESS_GRPC("VLESS + gRPC", "TCP", true),
    VMESS_WEBSOCKET("VMess + WebSocket", "TCP", true),
    TROJAN_TLS("Trojan + TLS", "TCP", true),
    SHADOWSOCKS_2022("Shadowsocks 2022", "TCP/UDP", false),
    HYSTERIA2("Hysteria2", "UDP/QUIC", true),
    TUIC_V5("TUIC v5", "UDP/QUIC", true),
    WIREGUARD("WireGuard", "UDP", false),
    OPENVPN("OpenVPN", "UDP/TCP", true)
}

data class PanelCapabilities(
    val panel: PanelType,
    val protocols: Set<TunnelProtocol>,
    val supportsHostSettings: Boolean,
    val supportsApiAutomation: Boolean
)

object PanelCapabilityMatrix {
    private val xray = setOf(
        TunnelProtocol.VLESS_REALITY,
        TunnelProtocol.VLESS_XHTTP,
        TunnelProtocol.VLESS_GRPC,
        TunnelProtocol.VMESS_WEBSOCKET,
        TunnelProtocol.TROJAN_TLS,
        TunnelProtocol.SHADOWSOCKS_2022
    )

    private val matrix = mapOf(
        PanelType.MARZBAN to PanelCapabilities(PanelType.MARZBAN, xray, true, true),
        PanelType.MARZNESHIN to PanelCapabilities(PanelType.MARZNESHIN, xray, true, true),
        PanelType.PASARGUARD to PanelCapabilities(
            PanelType.PASARGUARD,
            xray + TunnelProtocol.WIREGUARD + TunnelProtocol.HYSTERIA2,
            true, true
        ),
        PanelType.HIDDIFY to PanelCapabilities(
            PanelType.HIDDIFY,
            xray + TunnelProtocol.HYSTERIA2 + TunnelProtocol.TUIC_V5,
            true, true
        ),
        PanelType.THREE_X_UI to PanelCapabilities(
            PanelType.THREE_X_UI,
            xray + TunnelProtocol.WIREGUARD + TunnelProtocol.HYSTERIA2,
            true, true
        ),
        PanelType.REMNAWAVE to PanelCapabilities(
            PanelType.REMNAWAVE,
            xray + TunnelProtocol.HYSTERIA2,
            true, true
        ),
        PanelType.ALIREZA_X_UI to PanelCapabilities(
            PanelType.ALIREZA_X_UI, xray, true, true
        )
    )

    fun forPanel(panel: PanelType): PanelCapabilities = checkNotNull(matrix[panel])
}

data class InboundChoice(
    val protocol: TunnelProtocol,
    val port: Int
)

object IranInboundRecommender {
    fun recommend(panel: PanelType): List<TunnelProtocol> {
        val supported = PanelCapabilityMatrix.forPanel(panel).protocols
        val preferred = listOf(
            TunnelProtocol.VLESS_REALITY,
            TunnelProtocol.VLESS_XHTTP,
            TunnelProtocol.HYSTERIA2
        )
        return preferred.filter(supported::contains).take(3)
    }
}
