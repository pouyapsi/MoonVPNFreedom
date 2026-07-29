package com.moonvpn.freedom.data.remote

import com.moonvpn.freedom.data.remote.dto.PaymentVerificationRequest
import com.moonvpn.freedom.data.remote.dto.PaymentVerificationResponse

class FakeMoonVpnApi : MoonVpnApi {

    override suspend fun verifyPayment(
        request: PaymentVerificationRequest
    ): PaymentVerificationResponse {

        return PaymentVerificationResponse(
            verified = false,
            license = null,
            message = "Payment verification is not connected to the backend yet."
        )
    }
}