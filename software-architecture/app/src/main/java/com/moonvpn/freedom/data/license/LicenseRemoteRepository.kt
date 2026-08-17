package com.moonvpn.freedom.data.license

import com.moonvpn.freedom.data.remote.MoonVpnApi
import com.moonvpn.freedom.data.remote.dto.PaymentVerificationRequest

class LicenseRemoteRepository(
    private val api: MoonVpnApi
) {

    suspend fun verifyPayment(
        memoTag: String,
        transactionHash: String
    ): LicenseActivationResult {

        if (memoTag.isBlank()) {
            return LicenseActivationResult.Failed(
                "Payment tag is empty."
            )
        }

        if (transactionHash.isBlank()) {
            return LicenseActivationResult.Failed(
                "Transaction hash is empty."
            )
        }

        val response = api.verifyPayment(
            PaymentVerificationRequest(
                memoTag = memoTag,
                transactionHash = transactionHash,
                licenseId = LicenseRepository.getState().licenseId
            )
        )

        if (!response.verified || response.license == null) {
            return LicenseActivationResult.Failed(
                response.message ?: "Payment could not be verified."
            )
        }

        return LicenseActivationResult.Success(
            licenseId = response.license.licenseId,
            expiresAt = response.license.expiresAt
        )
    }
}
