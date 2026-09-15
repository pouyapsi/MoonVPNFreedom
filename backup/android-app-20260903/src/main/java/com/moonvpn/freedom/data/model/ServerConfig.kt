package com.moonvpn.freedom.data.model

enum class PanelType(val displayName: String, val supportsMigration: Boolean) {
    MARZBAN("Marzban (مرزبان)", true),
    MARZNESHIN("Marzneshin", true),
    PASARGUARD("PasarGuard", true),
    THREE_X_UI("3x-ui", true),
    HIDDIFY("Hiddify Manager", true),
    REMNAWAVE("Remnawave", true),
    ALIREZA_X_UI("Alireza X-UI", false)
}

enum class InboundProtocol(val displayName: String, val category: String) {
    VLESS_REALITY("VLESS + Reality", "Xray"),
    VLESS_GRPC("VLESS + gRPC", "Xray"),
    VLESS_WS("VLESS + WebSocket", "Xray"),
    VMESS_GRPC("VMess + gRPC", "Xray"),
    VMESS_WS("VMess + WebSocket", "Xray"),
    TROJAN_TLS("Trojan + TLS", "Xray"),
    SHADOWSOCKS_2022("Shadowsocks 2022", "Shadowsocks"),
    WIREGUARD("WireGuard", "VPN"),
    OPENVPN("OpenVPN", "VPN"),
    HYSTERIA_2("Hysteria 2", "UDP/QUIC"),
    TUIC_V5("TUIC v5", "UDP/QUIC")
}

data class SSHCredentials(
    val host: String = "",
    val sshPort: Int = 22,
    val username: String = "root",
    val password: String = ""
)

data class RelayCredentials(
    val enabled: Boolean = false,
    val relayIp: String = "",
    val sshPort: Int = 22,
    val username: String = "root",
    val password: String = ""
)

data class ServerConfig(
    val credentials: SSHCredentials = SSHCredentials(),
    val relayCredentials: RelayCredentials = RelayCredentials(),
    val isPlusUser: Boolean = false,
    val selectedPanel: PanelType = PanelType.MARZBAN,
    val selectedInbounds: Set<InboundProtocol> = setOf(InboundProtocol.VLESS_REALITY),
    val panelUsername: String = "admin",
    val panelPassword: String = "",
    val generatedConfigUrl: String = "",
    val panelAccessUrl: String = "",
    val activePingMs: Int = 0,
    val ipLimit: Int = 3
) {
    val serverIp: String get() = credentials.host
}
