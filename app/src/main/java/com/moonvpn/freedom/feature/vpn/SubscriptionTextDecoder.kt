package com.moonvpn.freedom.feature.vpn

import android.util.Base64

object SubscriptionTextDecoder {
    fun candidateDocuments(raw: String): List<String> {
        val text = decodeWrapper(raw.trim())
        val links = text.lineSequence().map(String::trim)
            .filter { line -> SUPPORTED_SCHEMES.any { line.startsWith(it, true) } }
            .take(MAX_CANDIDATES).toList()
        return links.ifEmpty { listOf(text) }
    }

    private fun decodeWrapper(value: String): String {
        if (SUPPORTED_SCHEMES.any { value.contains(it, true) } || value.startsWith("{") || value.startsWith("[")) {
            return value
        }
        return runCatching {
            String(Base64.decode(value, Base64.DEFAULT), Charsets.UTF_8)
                .takeIf { decoded ->
                    SUPPORTED_SCHEMES.any { decoded.contains(it, true) } ||
                        XrayShareMetadata.isXrayDocument(decoded)
                }
        }.getOrNull() ?: value
    }

    private val SUPPORTED_SCHEMES = listOf(
        "vless://", "vmess://", "trojan://", "ss://", "hysteria2://", "hy2://",
        "socks://", "http://"
    )
    private const val MAX_CANDIDATES = 50
}
