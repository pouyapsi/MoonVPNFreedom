package com.moonvpn.freedom.data.auth

import android.content.Context
import com.moonvpn.freedom.data.license.LicenseRepository
import com.moonvpn.freedom.data.security.SecurePreferenceBlob
import org.json.JSONObject

object AuthSessionRepository {
    private var context: Context? = null
    private var session: AuthSession? = null
    private var secureStorage: SecurePreferenceBlob? = null

    fun initialize(applicationContext: Context) {
        context = applicationContext.applicationContext
        secureStorage = SecurePreferenceBlob(context!!, SECURE_PREFERENCES, KEY_ALIAS)
        val record = secureStorage?.read()?.let(::parseRecord) ?: migrateLegacy()
        val token = record?.optString("token").orEmpty()
        val userId = record?.optString("user_id").orEmpty()
        val email = record?.optString("email").orEmpty()
        val username = record?.optString("username").orEmpty()
        val role = record?.optString("role", "user").orEmpty()
        session = if (token.isNotBlank() && userId.isNotBlank()) {
            AuthSession(token, userId, email, username, role)
        } else {
            null
        }
        if (session != null) {
            when (record?.optString("plan")?.lowercase()) {
                "plus" -> LicenseRepository.activatePlus(
                    licenseId = userId,
                    expiresAt = record.optLong("expires_at", Long.MIN_VALUE)
                        .takeUnless { it == Long.MIN_VALUE }
                )
                "free" -> LicenseRepository.setFree(forceDowngrade = true)
            }
        }
    }

    fun save(response: AuthResponse) {
        session = AuthSession(
            token = response.token,
            userId = response.userId,
            email = response.email,
            username = response.username,
            role = response.role
        )
        secureStorage?.write(JSONObject()
            .put("token", response.token)
            .put("user_id", response.userId)
            .put("email", response.email)
            .put("username", response.username)
            .put("role", response.role)
            .put("plan", response.plan.lowercase())
            .put("permanent", response.permanent)
            .put("expires_at", response.expiresAt ?: JSONObject.NULL)
            .toString())
        legacyPreferences()?.edit()?.clear()?.apply()

        if (response.plan.equals("plus", ignoreCase = true)) {
            LicenseRepository.activatePlus(response.userId, response.expiresAt)
        } else {
            LicenseRepository.setFree(forceDowngrade = true)
        }
    }

    fun current(): AuthSession? = session

    fun authorizationHeader(): String? = session?.token?.let { "Bearer $it" }

    fun clear() {
        session = null
        secureStorage?.clear()
        legacyPreferences()?.edit()?.clear()?.apply()
        LicenseRepository.setFree(forceDowngrade = true)
    }

    private fun parseRecord(raw: String): JSONObject? = runCatching { JSONObject(raw) }.getOrNull()

    private fun migrateLegacy(): JSONObject? {
        val preferences = legacyPreferences() ?: return null
        val token = preferences.getString("token", null).orEmpty()
        val userId = preferences.getString("user_id", null).orEmpty()
        if (token.isBlank() || userId.isBlank()) {
            preferences.edit().clear().apply()
            return null
        }
        val record = JSONObject()
            .put("token", token)
            .put("user_id", userId)
            .put("email", preferences.getString("email", "").orEmpty())
            .put("username", preferences.getString("username", "").orEmpty())
            .put("plan", preferences.getString("plan", "free").orEmpty())
            .put("permanent", preferences.getBoolean("permanent", false))
        val expiresAt = preferences.getLong("expires_at", Long.MIN_VALUE)
        record.put("expires_at", if (expiresAt == Long.MIN_VALUE) JSONObject.NULL else expiresAt)
        secureStorage?.write(record.toString())
        preferences.edit().clear().apply()
        return record
    }

    private fun legacyPreferences() =
        context?.getSharedPreferences(LEGACY_PREFERENCES, Context.MODE_PRIVATE)

    private const val LEGACY_PREFERENCES = "account_session"
    private const val SECURE_PREFERENCES = "account_session_secure"
    private const val KEY_ALIAS = "moongate_account_session_v1"
}
