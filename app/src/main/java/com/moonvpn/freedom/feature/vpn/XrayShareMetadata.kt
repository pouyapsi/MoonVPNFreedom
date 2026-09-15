package com.moonvpn.freedom.feature.vpn

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI

/** libXray share conversion stores display names in the runtime source-bind field. */
internal object XrayShareMetadata {
    fun detachNames(config: JSONObject, source: String): Map<Int, String> {
        if (isXrayDocument(source)) return emptyMap()
        val outbounds = config.optJSONArray("outbounds") ?: return emptyMap()
        return buildMap {
            for (index in 0 until outbounds.length()) {
                val outbound = outbounds.optJSONObject(index) ?: continue
                normalizeRealityClient(outbound)
                normalizeWebSocketAlpn(outbound)
                normalizeTrojanPassword(outbound, source)
                val name = outbound.remove("sendThrough") as? String ?: continue
                put(index, name.replace(Regex("[\\r\\n\\t]"), " ").trim().take(64))
            }
        }
    }

    fun runtimeJson(candidate: XrayCandidate): String {
        if (!candidate.convertedShare) return candidate.xrayJson
        val config = JSONObject(candidate.xrayJson)
        val outbounds = config.optJSONArray("outbounds") ?: return candidate.xrayJson
        for (index in 0 until outbounds.length()) {
            val outbound = outbounds.optJSONObject(index) ?: continue
            outbound.remove("sendThrough")
            normalizeRealityClient(outbound)
            normalizeWebSocketAlpn(outbound)
        }
        return config.toString()
    }

    private fun normalizeRealityClient(outbound: JSONObject) {
        val stream = outbound.optJSONObject("streamSettings") ?: return
        if (!stream.optString("security").equals("reality", ignoreCase = true)) return
        val reality = stream.optJSONObject("realitySettings") ?: return
        SERVER_REALITY_FIELDS.forEach(reality::remove)
    }

    private fun normalizeWebSocketAlpn(outbound: JSONObject) {
        val stream = outbound.optJSONObject("streamSettings") ?: return
        if (!stream.optString("network").equals("ws", ignoreCase = true) ||
            !stream.optString("security").equals("tls", ignoreCase = true)
        ) return
        val tls = stream.optJSONObject("tlsSettings") ?: return
        // Xray WebSocket is HTTP/1.1. A generated link that advertises h2 first
        // can negotiate HTTP/2 and then be reset before the WebSocket upgrade.
        tls.put("alpn", JSONArray().put("http/1.1"))
    }

    private fun normalizeTrojanPassword(outbound: JSONObject, source: String) {
        if (!outbound.optString("protocol").equals("trojan", ignoreCase = true) ||
            !source.trim().startsWith("trojan://", ignoreCase = true)
        ) return
        val password = runCatching { URI(source.trim()).userInfo }
            .getOrNull()?.takeIf(String::isNotBlank) ?: return
        val settings = outbound.optJSONObject("settings") ?: JSONObject().also {
            outbound.put("settings", it)
        }
        // libXray 26.7.28 can misread percent-encoded 3x-ui Trojan userinfo.
        // URI.userInfo decodes percent escapes without treating '+' as a space.
        settings.put("password", password)
    }

    fun isXrayDocument(source: String): Boolean {
        val text = source.trim()
        return runCatching {
            when {
                text.startsWith("{") -> JSONObject(text).optJSONArray("outbounds") != null
                text.startsWith("[") -> {
                    val configs = JSONArray(text)
                    configs.length() > 0 && (0 until configs.length()).all {
                        configs.optJSONObject(it)?.optJSONArray("outbounds") != null
                    }
                }
                else -> false
            }
        }.getOrDefault(false)
    }

    private val SERVER_REALITY_FIELDS = setOf(
        "show", "target", "dest", "type", "xver", "serverNames", "privateKey",
        "minClientVer", "maxClientVer", "maxTimeDiff", "shortIds", "mldsa65Seed",
        "limitFallbackUpload", "limitFallbackDownload"
    )
}
