package com.moonvpn.freedom.data.license

class LicenseService(
    private val remoteRepository: LicenseRemoteRepository
) {

    suspend fun verifyAndActivate(
        memoTag: String,
        transactionHash: String
    ): LicenseActivationResult {

        val result = remoteRepository.verifyPayment(
            memoTag = memoTag,
            transactionHash = transactionHash
        )

        if (result is LicenseActivationResult.Success) {
            LicenseRepository.activatePlus(
                licenseId = result.licenseId,
                expiresAt = result.expiresAt
            )
        }

        return result
    }
}