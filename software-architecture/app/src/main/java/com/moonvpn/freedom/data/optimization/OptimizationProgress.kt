package com.moonvpn.freedom.data.optimization

data class OptimizationProgress(
    val stage: OptimizationStage,
    val message: String,
    val completed: Boolean = false
)