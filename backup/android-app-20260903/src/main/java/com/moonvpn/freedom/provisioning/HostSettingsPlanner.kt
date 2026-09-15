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
    private const val REALITY_COVER_SNI = "www.cloudflare.com"

    fun create(domain: String, choices: List<InboundChoice>): List<HostSetting> =
        choices.map { choice ->
            val tls = choice.protocol.needsTls
            val reality = choice.protocol == TunnelProtocol.VLESS_REALITY
            HostSetting(
                protocol = choice.protocol,
                address = domain,
                port = choice.port,
                sni = when {
                    reality -> REALITY_COVER_SNI
                    tls -> domain
                    else -> null
                },
                host = domain.takeIf { choice.protocol in setOf(
                    TunnelProtocol.VLESS_WEBSOCKET,
                    TunnelProtocol.VLESS_XHTTP,
                    TunnelProtocol.VMESS_WEBSOCKET
                ) },
                security = when {
                    reality -> "inbound_default"
                    tls -> "tls"
                    else -> "none"
                },
                alpn = if (tls) listOf("h2", "http/1.1") else emptyList(),
                fingerprint = "chrome".takeIf { tls || reality }
            )
        }
}
