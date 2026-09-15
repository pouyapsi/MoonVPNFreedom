package com.moonvpn.freedom.data.license

data class PlanAccess(
    val status: LicenseStatus,
    val canUseFreeServer: Boolean,
    val canManagePanel: Boolean,
    val canConfigureRelay: Boolean,
    val canMigratePanel: Boolean,
    val canUseAdvancedInbounds: Boolean
) {

    companion object {

        fun fromRepository(): PlanAccess {
            val status = LicenseRepository.getStatus()
            val plus = status == LicenseStatus.PLUS_ACTIVE

            return PlanAccess(
                status = status,
                canUseFreeServer = status == LicenseStatus.FREE || plus,
                canManagePanel = plus,
                canConfigureRelay = plus,
                canMigratePanel = plus,
                canUseAdvancedInbounds = plus
            )
        }
    }
}