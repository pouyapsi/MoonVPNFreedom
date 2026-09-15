package com.moonvpn.freedom.data.remote.dto

data class LicenseResponse(
    val licenseId: String,
    val plan: String,
    val active: Boolean,
    val expiresAt: Long?
)