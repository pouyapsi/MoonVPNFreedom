package com.moonvpn.freedom.data.network

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object OptimizationBenchmarkStore {

    private val _before =
        MutableStateFlow<OptimizationBenchmark?>(null)

    private val _after =
        MutableStateFlow<OptimizationBenchmark?>(null)

    private val _comparison =
        MutableStateFlow<BenchmarkComparison?>(null)

    val before: StateFlow<OptimizationBenchmark?> =
        _before.asStateFlow()

    val after: StateFlow<OptimizationBenchmark?> =
        _after.asStateFlow()

    val comparison: StateFlow<BenchmarkComparison?> =
        _comparison.asStateFlow()

    fun saveBefore(
        value: OptimizationBenchmark
    ) {
        _before.value = value
    }

    fun saveAfter(
        value: OptimizationBenchmark
    ) {
        _after.value = value
    }

    fun saveComparison(
        value: BenchmarkComparison
    ) {
        _comparison.value = value
    }

    fun clear() {
        _before.value = null
        _after.value = null
        _comparison.value = null
    }
}