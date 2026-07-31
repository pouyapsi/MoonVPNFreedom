package com.moonvpn.freedom.provisioning

data class HostSetting(
    val protocol: TunnelProtocol,
    val address: String,
    val port: Int,
    val sni: String?,
    val host: String?,
    val security: String,
    val alpn: List<String>,
    val fingerprint: String?
)

object HostSettingsPlanner {
    fun create(domain: String, choices: List<InboundChoice>): List<HostSetting> =
        choices.map { choice ->
            val tls = choice.protocol.needsTls
            HostSetting(
                protocol = choice.protocol,
                address = domain,
                port = choice.port,
                sni = domain.takeIf { tls || choice.protocol == TunnelProtocol.VLESS_REALITY },
                host = domain.takeIf { choice.protocol in setOf(
                    TunnelProtocol.VLESS_XHTTP,
                    TunnelProtocol.VMESS_WEBSOCKET
                ) },
                security = when {
                    choice.protocol == TunnelProtocol.VLESS_REALITY -> "reality"
                    tls -> "tls"
                    else -> "none"
                },
                alpn = if (tls) listOf("h2", "http/1.1") else emptyList(),
                fingerprint = "chrome".takeIf { tls || choice.protocol == TunnelProtocol.VLESS_REALITY }
            )
        }
}
