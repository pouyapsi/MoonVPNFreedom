package com.moonvpn.freedom.data.network

data class TcpTuningVerificationResult(
    val verified: Boolean,
    val bbrVerified: Boolean,
    val fqVerified: Boolean,
    val actualCongestionControl: String?,
    val actualQdisc: String?,
    val message: String
)