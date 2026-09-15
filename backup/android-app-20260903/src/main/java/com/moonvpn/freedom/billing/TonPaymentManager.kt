package com.moonvpn.freedom.billing

import java.util.UUID

object TonPaymentManager {

    const val RECEIVER_WALLET_ADDRESS =
        "UQDkEMtTVrL9RjaWEdANbp3cSVqLhKFcGRrUPOOuDa2YYk9u"

    const val PLUS_TIER_PRICE_TON = 4.0
    const val PLUS_VALIDITY_DAYS = 30

    fun generateUniqueMemoTag(): String {
        return UUID.randomUUID()
            .toString()
            .replace("-", "")
            .take(8)
            .uppercase()
    }

    fun createPaymentRequest(): TonPaymentRequest {
        return TonPaymentRequest(
            walletAddress = RECEIVER_WALLET_ADDRESS,
            amountTon = PLUS_TIER_PRICE_TON,
            memoTag = generateUniqueMemoTag()
        )
    }

    /**
     * Payment verification is intentionally NOT performed locally.
     *
     * The backend must verify:
     * - destination wallet
     * - exact amount
     * - memo/tag
     * - transaction status
     * - transaction uniqueness
     *
     * Only after backend verification should Plus be activated.
     */
    fun verifyTransaction(
        memoTag: String,
        onResult: (Boolean) -> Unit
    ) {
        require(memoTag.isNotBlank()) {
            "Memo tag cannot be empty."
        }

        onResult(false)
    }
}
