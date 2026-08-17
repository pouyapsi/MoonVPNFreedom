package com.moonvpn.freedom.data.network

import com.moonvpn.freedom.data.optimization.OptimizationAction

data class TcpOptimizationDecision(
    val actions: List<OptimizationAction>,
    val requiresUserConfirmation: Boolean,
    val message: String
)