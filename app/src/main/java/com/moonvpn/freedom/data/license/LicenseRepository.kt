package com.moonvpn.freedom.data.license

import android.content.Context
import com.moonvpn.freedom.data.security.SecurePreferenceBlob
import org.json.JSONObject

object LicenseRepository {

    private var state = LicenseState()
    private var context: Context? = null
    private var secureStorage: SecurePreferenceBlob? = null

    fun initialize(applicationContext: Context) {
        context = applicationContext.applicationContext
        secureStorage = SecurePreferenceBlob(context!!, SECURE_PREFERENCES, KEY_ALIAS)
        val record = secureStorage?.read()?.let(::parseRecord) ?: migrateLegacy()
        val plan = record?.optString("plan")?.let {
            runCatching { PlanType.valueOf(it) }.getOrNull()
        } ?: return
        state = LicenseState(
            plan = plan,
            active = record.optBoolean("active", false),
            licenseId = if (record.isNull("license_id")) null
                else record.optString("license_id").takeIf(String::isNotBlank),
            expiresAt = record.optLong("expires_at", Long.MIN_VALUE)
                .takeUnless { it == Long.MIN_VALUE }
        )
    }

    fun getState(): LicenseState {
        return state
    }

    fun getStatus(): LicenseStatus {
        if (!state.active) {
            return LicenseStatus.INACTIVE
        }

        if (state.plan == PlanType.FREE) {
            return LicenseStatus.FREE
        }

        val expiresAt = state.expiresAt

        if (expiresAt != null &&
            System.currentTimeMillis() >= expiresAt
        ) {
            return LicenseStatus.PLUS_EXPIRED
        }

        return LicenseStatus.PLUS_ACTIVE
    }

    fun setFree(forceDowngrade: Boolean = false) {
        // Choosing the Free installation path is not the same thing as
        // cancelling an already active Plus account. Account entitlement is
        // changed only by an authenticated account response or logout.
        if (!forceDowngrade && isPlus()) return
        state = LicenseState(
            plan = PlanType.FREE,
            active = true
        )
        persist()
    }

    fun activatePlus(
        licenseId: String,
        expiresAt: Long?
    ) {
        state = LicenseState(
            plan = PlanType.PLUS,
            active = true,
            licenseId = licenseId,
            expiresAt = expiresAt
        )
        persist()
    }

    fun deactivate() {
        state = state.copy(
            active = false
        )
        persist()
    }

    fun isPlus(): Boolean {
        return getStatus() == LicenseStatus.PLUS_ACTIVE
    }

    private fun persist() {
        secureStorage?.write(JSONObject()
            .put("plan", state.plan.name)
            .put("active", state.active)
            .put("license_id", state.licenseId ?: JSONObject.NULL)
            .put("expires_at", state.expiresAt ?: JSONObject.NULL)
            .toString())
        legacyPreferences()?.edit()?.clear()?.apply()
    }

    private fun parseRecord(raw: String): JSONObject? = runCatching { JSONObject(raw) }.getOrNull()

    private fun migrateLegacy(): JSONObject? {
        val preferences = legacyPreferences() ?: return null
        val plan = preferences.getString("plan", null) ?: return null
        val record = JSONObject()
            .put("plan", plan)
            .put("active", preferences.getBoolean("active", false))
            .put("license_id", preferences.getString("license_id", null) ?: JSONObject.NULL)
        val expiresAt = preferences.getLong("expires_at", Long.MIN_VALUE)
        record.put("expires_at", if (expiresAt == Long.MIN_VALUE) JSONObject.NULL else expiresAt)
        secureStorage?.write(record.toString())
        preferences.edit().clear().apply()
        return record
    }

    private fun legacyPreferences() =
        context?.getSharedPreferences(LEGACY_PREFERENCES, Context.MODE_PRIVATE)

    private const val LEGACY_PREFERENCES = "license_state"
    private const val SECURE_PREFERENCES = "license_state_secure"
    private const val KEY_ALIAS = "moongate_license_state_v1"
}
