package com.moonvpn.freedom.billing

import com.moonvpn.freedom.data.license.LicenseService
import com.moonvpn.freedom.data.license.LicenseServiceFactory

object PlusActivationFactory {

    fun create(
        service: LicenseService = LicenseServiceFactory.service
    ): PlusActivationManager {
        return PlusActivationManager(
            licenseService = service
        )
    }
}