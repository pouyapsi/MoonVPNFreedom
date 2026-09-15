package com.moonvpn.freedom.feature.vpn

import org.json.JSONArray
import org.json.JSONObject

object XrayTunConfigFactory {
    fun create(candidate: XrayCandidate, tunFd: Int): String {
        val imported = JSONObject(XrayShareMetadata.runtimeJson(candidate))
        val source = imported.optJSONArray("outbounds") ?: error("Candidate has no outbound.")
        val ordered = JSONArray()
        var selected: JSONObject? = null
        for (index in 0 until source.length()) {
            val outbound = source.getJSONObject(index)
            if (outbound.optString("tag") == candidate.outboundTag) selected = outbound
        }
        val chosen = checkNotNull(selected) { "Selected outbound is missing." }
        applyClientTuning(chosen, candidate.tuning)
        ordered.put(chosen)
        for (index in 0 until source.length()) {
            val outbound = source.getJSONObject(index)
            if (outbound !== chosen) ordered.put(outbound)
        }
        val dnsTag = uniqueTag(source, "moongate-dns")
        ordered.put(JSONObject().put("tag", dnsTag).put("protocol", "dns")
            .put("settings", JSONObject().put("rules", JSONArray().put(
                JSONObject().put("action", "hijack")
            ))))
        val dns = JSONObject()
            .put("servers", JSONArray(listOf(
                "https+local://1.1.1.1/dns-query",
                "https+local://8.8.8.8/dns-query"
            )))
            .put("queryStrategy", "UseIPv4")
            .put("enableParallelQuery", true)
        if (candidate.benchmarkHostIps.isNotEmpty()) {
            dns.put("hosts", JSONObject().put("speed.cloudflare.com",
                JSONArray(candidate.benchmarkHostIps)))
        }
        return JSONObject()
            .put("env", JSONObject().put("xray.tun.fd", tunFd.toString()))
            .put("log", JSONObject().put("loglevel", "warning"))
            .put("dns", dns)
            .put("routing", JSONObject().put("rules", JSONArray().put(
                JSONObject().put("type", "field").put("network", "tcp,udp")
                    .put("port", "53").put("outboundTag", dnsTag)
            )))
            .put("inbounds", JSONArray().put(
                JSONObject().put("tag", "tunIn").put("port", 0).put("protocol", "tun")
                    .put("settings", JSONObject().put("name", "moongate")
                        .put("mtu", candidate.tuning.mtu))
                    .put("sniffing", JSONObject().put("enabled", true)
                        .put("destOverride", JSONArray(listOf("http", "tls", "quic"))))
            ))
            .put("outbounds", ordered)
            .toString()
    }

    private fun uniqueTag(outbounds: JSONArray, base: String): String {
        val tags = (0 until outbounds.length()).mapNotNull {
            outbounds.optJSONObject(it)?.optString("tag")?.takeIf(String::isNotBlank)
        }.toSet()
        return generateSequence(base) { previous -> "$previous-1" }.first { it !in tags }
    }

    private fun applyClientTuning(outbound: JSONObject, profile: VpnTuningProfile) {
        when (profile.mux) {
            MuxPreference.PRESERVE -> Unit
            MuxPreference.DISABLED -> outbound.put("mux", JSONObject()
                .put("enabled", false).put("concurrency", -1))
            MuxPreference.ENABLED -> outbound.put("mux", JSONObject()
                .put("enabled", true).put("concurrency", profile.muxConcurrency)
                .put("xudpConcurrency", 4).put("xudpProxyUDP443", "skip"))
        }
        if (profile.keepAliveIdleSeconds != null || profile.keepAliveIntervalSeconds != null) {
            val stream = outbound.optJSONObject("streamSettings") ?: JSONObject().also {
                outbound.put("streamSettings", it)
            }
            val sockopt = stream.optJSONObject("sockopt") ?: JSONObject().also {
                stream.put("sockopt", it)
            }
            profile.keepAliveIdleSeconds?.let { sockopt.put("tcpKeepAliveIdle", it) }
            profile.keepAliveIntervalSeconds?.let { sockopt.put("tcpKeepAliveInterval", it) }
        }
    }
}
