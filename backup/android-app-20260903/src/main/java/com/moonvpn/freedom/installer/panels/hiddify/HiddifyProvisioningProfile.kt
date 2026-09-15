package com.moonvpn.freedom.installer.panels.hiddify

import com.moonvpn.freedom.provisioning.InboundChoice
import com.moonvpn.freedom.provisioning.TunnelProtocol

/**
 * Converts MoonGate's protocol choices to stable, versioned Hiddify profile IDs.
 * Hiddify owns the actual ports; these IDs select its generated proxy rows.
 */
internal object HiddifyProvisioningProfile {
    private val profileByProtocol = mapOf(
        TunnelProtocol.VLESS_REALITY to "vless_reality",
        TunnelProtocol.VLESS_TLS to "vless_tls",
        TunnelProtocol.VLESS_XHTTP to "vless_xhttp",
        TunnelProtocol.VLESS_GRPC to "vless_grpc",
        TunnelProtocol.VMESS_WEBSOCKET to "vmess_ws",
        TunnelProtocol.TROJAN_TLS to "trojan_tls",
        TunnelProtocol.SHADOWSOCKS_2022 to "shadowsocks_2022",
        TunnelProtocol.HYSTERIA2 to "hysteria2",
        TunnelProtocol.TUIC_V5 to "tuic_v5"
    )

    private val defaultProfiles = listOf(
        "vless_reality",
        "vless_xhttp",
        "hysteria2"
    )

    fun serialize(requestedInbounds: List<InboundChoice>): Result<String> = runCatching {
        if (requestedInbounds.isEmpty()) return@runCatching defaultProfiles.joinToString(",")

        val unsupported = requestedInbounds
            .map(InboundChoice::protocol)
            .distinct()
            .filterNot(profileByProtocol::containsKey)
        require(unsupported.isEmpty()) {
            "Hiddify does not support the selected protocols: ${unsupported.joinToString { it.title }}"
        }

        requestedInbounds
            .mapNotNull { profileByProtocol[it.protocol] }
            .distinct()
            .joinToString(",")
            .also { require(it.isNotBlank()) { "Select at least one Hiddify protocol." } }
    }
}
