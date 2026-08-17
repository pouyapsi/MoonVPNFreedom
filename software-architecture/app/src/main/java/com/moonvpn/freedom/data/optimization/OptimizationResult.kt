package com.moonvpn.freedom.data.optimization

data class OptimizationResult(
    val success: Boolean,
    val report: OptimizationReport? = null,
    val error: String? = null
)