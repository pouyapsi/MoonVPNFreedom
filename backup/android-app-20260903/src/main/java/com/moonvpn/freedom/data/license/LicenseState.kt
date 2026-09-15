package com.moonvpn.freedom.data.license

data class LicenseState(
    val plan: PlanType = PlanType.FREE,
    val active: Boolean = true,
    val licenseId: String? = null,
    val expiresAt: Long? = null
) {
    fun isPlus(): Boolean {
        if (plan != PlanType.PLUS || !active) {
            return false
        }

        val expiry = expiresAt ?: return true

        return System.currentTimeMillis() < expiry
    }
}