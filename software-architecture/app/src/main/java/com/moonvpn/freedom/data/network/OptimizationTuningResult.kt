package com.moonvpn.freedom.data.network

data class OptimizationTuningResult(
    val success: Boolean,
    val kept: Boolean,
    val rolledBack: Boolean,
    val before: OptimizationBenchmark,
    val after: OptimizationBenchmark?,
    val comparison: BenchmarkComparison?,
    val message: String
)