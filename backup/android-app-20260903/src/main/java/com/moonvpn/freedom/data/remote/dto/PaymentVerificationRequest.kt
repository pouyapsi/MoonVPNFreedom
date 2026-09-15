package com.moonvpn.freedom.data.remote.dto

data class PaymentVerificationRequest(
    val memoTag: String,
    val transactionHash: String,
    val licenseId: String? = null
)
