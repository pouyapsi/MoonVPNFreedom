package com.moonvpn.freedom.data.license

import android.content.Context

object LicenseRepository {

    private var state = LicenseState()
    private var context: Context? = null

    fun initialize(applicationContext: Context) {
        context = applicationContext.applicationContext
        val preferences = context!!.getSharedPreferences("license_state", Context.MODE_PRIVATE)
        val plan = preferences.getString("plan", null)?.let {
            runCatching { PlanType.valueOf(it) }.getOrNull()
        } ?: return
        state = LicenseState(
            plan = plan,
            active = preferences.getBoolean("active", false),
            licenseId = preferences.getString("license_id", null),
            expiresAt = preferences.getLong("expires_at", Long.MIN_VALUE)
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
        val editor = context?.getSharedPreferences("license_state", Context.MODE_PRIVATE)
            ?.edit() ?: return
        editor.putString("plan", state.plan.name)
            .putBoolean("active", state.active)
            .putString("license_id", state.licenseId)
        if (state.expiresAt == null) editor.remove("expires_at")
        else editor.putLong("expires_at", state.expiresAt!!)
        editor.apply()
    }
}
