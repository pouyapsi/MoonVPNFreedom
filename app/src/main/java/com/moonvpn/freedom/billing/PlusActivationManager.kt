package com.moonvpn.freedom.billing

import com.moonvpn.freedom.data.license.LicenseActivationResult
import com.moonvpn.freedom.data.license.LicenseService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class PlusActivationManager(
    private val licenseService: LicenseService
) {

    suspend fun activate(
        memoTag: String,
        transactionHash: String
    ): LicenseActivationResult {

        return withContext(Dispatchers.IO) {
            licenseService.verifyAndActivate(
                memoTag = memoTag,
                transactionHash = transactionHash
            )
        }
    }
}