package com.moonvpn.freedom.feature.billing

sealed interface PlusPaymentResult {

    data object Idle : PlusPaymentResult

    data object Verifying : PlusPaymentResult

    data class Success(
        val licenseId: String,
        val expiresAt: Long?
    ) : PlusPaymentResult

    data class Failure(
        val message: String
    ) : PlusPaymentResult
}