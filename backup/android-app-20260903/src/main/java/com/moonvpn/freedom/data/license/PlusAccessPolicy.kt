package com.moonvpn.freedom.data.license

object PlusAccessPolicy {

    fun canManagePanel(): Boolean {
        return LicenseRepository.isPlus()
    }

    fun canConfigureRelay(): Boolean {
        return LicenseRepository.isPlus()
    }

    fun canMigratePanel(): Boolean {
        return LicenseRepository.isPlus()
    }

    fun canConfigureAdvancedInbounds(): Boolean {
        return LicenseRepository.isPlus()
    }

    fun canChangePanelCredentials(): Boolean {
        return LicenseRepository.isPlus()
    }
}