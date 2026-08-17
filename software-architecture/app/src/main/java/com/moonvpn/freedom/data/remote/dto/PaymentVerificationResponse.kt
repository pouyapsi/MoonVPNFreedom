package com.moonvpn.freedom.data.remote.dto

data class PaymentVerificationResponse(
    val verified: Boolean,
    val license: LicenseResponse? = null,
    val message: String? = null
)