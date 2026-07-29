package com.moonvpn.freedom.billing

import java.util.UUID

object TonPaymentManager {
    const val RECEIVER_WALLET_ADDRESS = "UQDkEMtTVrL9RjaWEdANbp3cSVqLhKFcGRrUPOOuDa2YYk9u"
    const val PLUS_TIER_PRICE_TON = 4.0

    fun generateUniqueMemoTag(): String {
        return UUID.randomUUID().toString().take(8).uppercase()
    }

    fun verifyTransaction(memoTag: String, onResult: (Boolean) -> Unit) {
        onResult(true) 
    }
}