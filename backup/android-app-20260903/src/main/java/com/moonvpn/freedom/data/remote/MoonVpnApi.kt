package com.moonvpn.freedom.data.remote

import com.moonvpn.freedom.data.remote.dto.PaymentVerificationRequest
import com.moonvpn.freedom.data.remote.dto.PaymentVerificationResponse

interface MoonVpnApi {

    suspend fun verifyPayment(
        request: PaymentVerificationRequest
    ): PaymentVerificationResponse
}