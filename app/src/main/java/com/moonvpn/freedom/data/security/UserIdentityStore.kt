package com.moonvpn.freedom.data.security

import android.content.Context
import org.json.JSONObject

data class SavedUserIdentity(
    val email: String = "",
    val telegramUserId: String = ""
)

class UserIdentityStore(context: Context) {
    private val storage = SecurePreferenceBlob(context, PREFERENCES, KEY_ALIAS)

    fun load(): SavedUserIdentity = storage.read()
        ?.let(UserIdentityCodec::decode)
        ?: SavedUserIdentity()

    fun save(email: String = "", telegramUserId: String = ""): SavedUserIdentity {
        val current = load()
        val updated = SavedUserIdentity(
            email = email.trim().ifBlank { current.email },
            telegramUserId = telegramUserId.trim().ifBlank { current.telegramUserId }
        )
        if (updated.email.isNotBlank() || updated.telegramUserId.isNotBlank()) {
            storage.write(UserIdentityCodec.encode(updated))
        }
        return updated
    }

    private companion object {
        const val PREFERENCES = "saved_user_identity_secure"
        const val KEY_ALIAS = "moongate_saved_user_identity_v1"
    }
}

internal object UserIdentityCodec {
    fun encode(identity: SavedUserIdentity): String = JSONObject()
        .put("email", identity.email.trim())
        .put("telegramUserId", identity.telegramUserId.trim())
        .toString()

    fun decode(raw: String): SavedUserIdentity? = runCatching {
        val value = JSONObject(raw)
        SavedUserIdentity(
            email = value.optString("email").take(254),
            telegramUserId = value.optString("telegramUserId").take(16)
        )
    }.getOrNull()
}
