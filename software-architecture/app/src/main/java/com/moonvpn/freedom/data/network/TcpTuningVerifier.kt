package com.moonvpn.freedom.data.network

import com.moonvpn.freedom.data.server.ServerConnectionInfo

class TcpTuningVerifier(
    private val inspector: TcpOptimizationInspector =
        TcpOptimizationInspector()
) {

    suspend fun verify(
        server: ServerConnectionInfo,
        expectedBbr: Boolean,
        expectedFq: Boolean
    ): TcpTuningVerificationResult {

        val status =
            inspector.inspect(server)

        val bbrVerified =
            if (expectedBbr) {
                status.bbrEnabled
            } else {
                true
            }

        val fqVerified =
            if (expectedFq) {
                status.fqEnabled
            } else {
                true
            }

        val verified =
            bbrVerified && fqVerified

        return TcpTuningVerificationResult(
            verified = verified,
            bbrVerified = bbrVerified,
            fqVerified = fqVerified,
            actualCongestionControl =
                status.currentCongestionControl,
            actualQdisc =
                status.currentQdisc,
            message =
                if (verified) {
                    "TCP optimization verified successfully."
                } else {
                    "TCP optimization verification failed."
                }
        )
    }
}