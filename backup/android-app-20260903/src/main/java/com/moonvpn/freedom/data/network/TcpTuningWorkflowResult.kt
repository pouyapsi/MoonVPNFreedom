package com.moonvpn.freedom.data.network

data class TcpTuningWorkflowResult(
    val applied: Boolean,
    val verified: Boolean,
    val rolledBack: Boolean,
    val snapshot: TcpTuningSnapshot?,
    val applyResult: TcpTuningApplyResult?,
    val verification: TcpTuningVerificationResult?,
    val message: String
)