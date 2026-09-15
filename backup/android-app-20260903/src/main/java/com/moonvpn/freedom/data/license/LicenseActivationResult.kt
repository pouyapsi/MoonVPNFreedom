package com.moonvpn.freedom.data.license

sealed interface LicenseActivationResult {

    data class Success(
        val licenseId: String,
        val expiresAt: Long?
    ) : LicenseActivationResult

    data class Failed(
        val message: String
    ) : LicenseActivationResult
}