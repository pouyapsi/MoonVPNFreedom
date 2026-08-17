package com.moonvpn.freedom.billing

data class TonPaymentRequest(
    val walletAddress: String,
    val amountTon: Double,
    val memoTag: String
)