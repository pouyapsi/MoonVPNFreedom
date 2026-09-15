package com.moonvpn.freedom.feature.vpn

import android.content.Context
import com.moonvpn.freedom.data.security.SecurePreferenceBlob
import java.net.URI
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject

internal class SavedSubscription(
    val id: String,
    val label: String,
    val source: String
) {
    override fun toString(): String = "SavedSubscription(id=$id, label=$label, source=<private>)"
}

internal class SavedSubscriptionStore(context: Context) {
    private val storage = SecurePreferenceBlob(context, PREFERENCES, KEY_ALIAS)

    fun load(): List<SavedSubscription> = storage.read()
        ?.let(SavedSubscriptionCodec::decode)
        .orEmpty()

    fun save(source: String, candidateLabel: String): List<SavedSubscription> {
        val normalized = source.trim()
        if (normalized.isBlank()) return load()
        val entry = SavedSubscription(
            id = SavedSubscriptionCodec.id(normalized),
            label = subscriptionLabel(normalized, candidateLabel),
            source = normalized
        )
        val updated = (listOf(entry) + load().filterNot { it.id == entry.id }).take(MAX_ENTRIES)
        storage.write(SavedSubscriptionCodec.encode(updated))
        return updated
    }

    fun remove(id: String): List<SavedSubscription> {
        val updated = load().filterNot { it.id == id }
        if (updated.isEmpty()) storage.clear() else storage.write(SavedSubscriptionCodec.encode(updated))
        return updated
    }

    private fun subscriptionLabel(source: String, fallback: String): String {
        val host = runCatching { URI(source).host }.getOrNull().orEmpty()
        return host.ifBlank { fallback.trim() }.ifBlank { "Subscription" }.take(48)
    }

    private companion object {
        const val MAX_ENTRIES = 12
        const val PREFERENCES = "saved_subscriptions_secure"
        const val KEY_ALIAS = "moongate_saved_subscriptions_v1"
    }
}

internal object SavedSubscriptionCodec {
    fun id(source: String): String = MessageDigest.getInstance("SHA-256")
        .digest(source.toByteArray(Charsets.UTF_8))
        .take(10)
        .joinToString("") { "%02x".format(it) }

    fun encode(entries: List<SavedSubscription>): String = JSONArray().apply {
        entries.forEach { entry ->
            put(JSONObject().put("id", entry.id).put("label", entry.label).put("source", entry.source))
        }
    }.toString()

    fun decode(raw: String): List<SavedSubscription> = runCatching {
        val values = JSONArray(raw)
        buildList {
            for (index in 0 until values.length()) {
                val item = values.getJSONObject(index)
                val source = item.optString("source").trim()
                if (source.isNotBlank()) {
                    add(
                        SavedSubscription(
                            id = item.optString("id").ifBlank { id(source) },
                            label = item.optString("label", "Subscription").take(48),
                            source = source
                        )
                    )
                }
            }
        }.distinctBy(SavedSubscription::id)
    }.getOrDefault(emptyList())
}
