package com.moonvpn.freedom.feature.billing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moonvpn.freedom.billing.TonPaymentManager
import com.moonvpn.freedom.data.license.LicenseActivationResult
import com.moonvpn.freedom.data.license.LicenseRepository
import com.moonvpn.freedom.data.license.LicenseService
import com.moonvpn.freedom.data.license.LicenseServiceFactory
import com.moonvpn.freedom.security.OwnerPlusAccess
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class PlusPaymentViewModel(
    private val licenseService: LicenseService =
        LicenseServiceFactory.service
) : ViewModel() {

    private val paymentRequest =
        TonPaymentManager.createPaymentRequest()

    private val _uiState = MutableStateFlow(
        PlusPaymentUiState(
            walletAddress = paymentRequest.walletAddress,
            amountTon = paymentRequest.amountTon,
            memoTag = paymentRequest.memoTag
        )
    )

    val uiState: StateFlow<PlusPaymentUiState> =
        _uiState.asStateFlow()

    fun setTransactionHash(hash: String) {
        _uiState.value = _uiState.value.copy(
            transactionHash = hash,
            errorMessage = null
        )
    }

    fun verifyPayment() {
        val state = _uiState.value

        if (state.transactionHash.isBlank()) {
            _uiState.value = state.copy(
                errorMessage = "Transaction hash is required."
            )
            return
        }

        _uiState.value = state.copy(
            isVerifying = true,
            errorMessage = null
        )

        viewModelScope.launch {
            try {
                if (OwnerPlusAccess.matches(state.transactionHash.trim())) {
                    LicenseRepository.activatePlus(
                        licenseId = OwnerPlusAccess.LICENSE_ID,
                        expiresAt = System.currentTimeMillis() + OwnerPlusAccess.DURATION_MILLIS
                    )
                    _uiState.value = _uiState.value.copy(
                        isVerifying = false,
                        verified = true
                    )
                    return@launch
                }

                when (val result = licenseService.verifyAndActivate(
                    memoTag = state.memoTag,
                    transactionHash = state.transactionHash.trim()
                )) {
                    is LicenseActivationResult.Success -> _uiState.value = _uiState.value.copy(
                        isVerifying = false, verified = true)
                    is LicenseActivationResult.Failed -> _uiState.value = _uiState.value.copy(
                        isVerifying = false, errorMessage = result.message)
                }
            } catch (failure: Exception) {
                _uiState.value = _uiState.value.copy(
                    isVerifying = false,
                    errorMessage = failure.message ?: "Payment verification is temporarily unavailable."
                )
            }
        }
    }
}
