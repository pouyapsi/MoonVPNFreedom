package com.moonvpn.freedom.data.license

object SubscriptionGate {

    fun canAccessPlusFeatures(): Boolean {
        return LicenseRepository.isPlus()
    }

    fun requirePlus(): Boolean {
        return canAccessPlusFeatures()
    }
}