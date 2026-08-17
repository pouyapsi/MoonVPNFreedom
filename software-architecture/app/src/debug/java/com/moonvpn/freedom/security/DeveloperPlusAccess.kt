package com.moonvpn.freedom.security

import com.moonvpn.freedom.data.license.LicenseRepository

object DeveloperPlusAccess {
    const val isAvailable: Boolean = true

    fun grant() {
        LicenseRepository.activatePlus(
            licenseId = "debug-owner-access",
            expiresAt = null
        )
    }
}
