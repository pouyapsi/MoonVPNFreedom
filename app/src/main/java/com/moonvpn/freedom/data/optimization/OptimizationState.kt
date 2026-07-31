package com.moonvpn.freedom.data.optimization

data class OptimizationState(
    val running: Boolean = false,
    val stage: OptimizationStage? = null,
    val message: String = "",
    val completed: Boolean = false,
    val error: String? = null
)
