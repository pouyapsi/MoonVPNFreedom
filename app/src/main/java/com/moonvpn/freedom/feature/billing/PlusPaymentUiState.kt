package com.moonvpn.freedom.feature.billing

data class PlusPaymentUiState(
    val walletAddress: String = "",
    val amountTon: Double = 4.0,
    val memoTag: String = "",
    val transactionHash: String = "",
    val isVerifying: Boolean = false,
    val verified: Boolean = false,
    val errorMessage: String? = null
)