package com.moonvpn.freedom.feature.billing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.moonvpn.freedom.data.license.LicenseService

class PlusPaymentViewModelFactory(
    private val licenseService: LicenseService
) : ViewModelProvider.Factory {

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(
        modelClass: Class<T>
    ): T {

        if (modelClass.isAssignableFrom(PlusPaymentViewModel::class.java)) {
            return PlusPaymentViewModel(
                licenseService = licenseService
            ) as T
        }

        throw IllegalArgumentException(
            "Unknown ViewModel class: ${modelClass.name}"
        )
    }
}