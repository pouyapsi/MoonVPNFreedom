package com.moonvpn.freedom.provisioning

internal data class RelayForwardingPlan(
    val tcpPorts: Set<Int>,
    val udpPorts: Set<Int>,
    val httpsTargets: List<RelayHttpsEndpoint>
)

internal object RelayForwardingPlanFactory {
    fun create(
        inboundRecords: List<String>,
        panelEndpoint: RelayHttpsEndpoint,
        subscriptionEndpoint: RelayHttpsEndpoint?
    ): RelayForwardingPlan {
        val targets = listOfNotNull(panelEndpoint, subscriptionEndpoint).distinct()
        val tcp = linkedSetOf<Int>()
        if (panelEndpoint.port == RelayHttpsEndpoint.DEFAULT_HTTPS_PORT) tcp += 80
        targets.mapTo(tcp) { it.port }
        val udp = linkedSetOf<Int>()

        inboundRecords.forEach { record ->
            val protocol = record.substringBefore(':').trim()
            val port = record.substringAfter(':', "").trim().toIntOrNull()
                ?.takeIf { it in 1..65535 } ?: return@forEach
            when (protocol) {
                "HYSTERIA2", "WIREGUARD" -> udp += port
                "SHADOWSOCKS_2022" -> {
                    tcp += port
                    udp += port
                }
                else -> tcp += port
            }
        }
        return RelayForwardingPlan(tcp, udp, targets)
    }
}
