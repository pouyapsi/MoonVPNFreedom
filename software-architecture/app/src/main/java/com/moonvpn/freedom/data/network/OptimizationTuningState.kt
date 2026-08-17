package com.moonvpn.freedom.data.network

data class OptimizationTuningState(
    val running: Boolean = false,
    val stage: OptimizationTuningStage =
        OptimizationTuningStage.IDLE,
    val result: OptimizationTuningResult? = null,
    val error: String? = null
)

enum class OptimizationTuningStage {
    IDLE,
    BASELINE,
    APPLYING,
    VERIFYING,
    BENCHMARKING,
    COMPARING,
    ROLLBACK,
    COMPLETED
}