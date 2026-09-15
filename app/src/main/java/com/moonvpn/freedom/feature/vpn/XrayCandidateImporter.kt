package com.moonvpn.freedom.feature.vpn

import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.security.MessageDigest

object XrayCandidateImporter {
    fun import(raw: String): List<XrayCandidate> = buildList {
        SubscriptionTextDecoder.candidateDocuments(raw).forEachIndexed { sourceIndex, source ->
            val payload = JSONObject().put("text", source)
            val data = runCatching {
                XrayNativeBridge.invoke("convertShareLinksToXrayJson", payload)
            }.getOrNull() ?: return@forEachIndexed
            // v26.7.28 returns the Xray config directly in `data`. Accept the
            // older wrapped form as well so an engine rollback remains safe.
            val config = data.optJSONObject("config")
                ?: data.takeIf { it.optJSONArray("outbounds") != null }
                ?: return@forEachIndexed
            val outbounds = config.optJSONArray("outbounds") ?: JSONArray()
            val names = XrayShareMetadata.detachNames(config, source)
            for (index in 0 until outbounds.length()) {
                val outbound = outbounds.optJSONObject(index) ?: continue
                val protocol = outbound.optString("protocol").lowercase()
                if (protocol in NON_PROXY_PROTOCOLS) continue
                val tag = outbound.optString("tag").ifBlank { "proxy-$index" }
                if (outbound.optString("tag").isBlank()) outbound.put("tag", tag)
                val label = names[index].orEmpty().ifBlank { linkLabel(source) }.ifBlank {
                    tag.takeIf(String::isNotBlank) ?: "${protocol.ifBlank { "config" }} ${sourceIndex + 1}"
                }.take(64)
                val json = config.toString()
                add(XrayCandidate(hash("$json\n$tag"), label, json, tag, convertedShare = true))
            }
        }
    }.distinctBy(XrayCandidate::id).take(50)

    private fun linkLabel(source: String): String {
        val fragment = source.substringAfterLast('#', "")
        return runCatching { URLDecoder.decode(fragment, "UTF-8") }.getOrDefault(fragment)
            .replace(Regex("[\\r\\n\\t]"), " ").trim()
    }

    private fun hash(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray()).take(12).joinToString("") { "%02x".format(it) }

    private val NON_PROXY_PROTOCOLS = setOf("freedom", "blackhole", "dns", "loopback")
}
