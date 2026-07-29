package com.moonvpn.freedom.data.license

object LicenseRepository {

    private var state = LicenseState()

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

    fun setFree() {
        state = LicenseState(
            plan = PlanType.FREE,
            active = true
        )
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
    }

    fun deactivate() {
        state = state.copy(
            active = false
        )
    }

    fun isPlus(): Boolean {
        return getStatus() == LicenseStatus.PLUS_ACTIVE
    }
}