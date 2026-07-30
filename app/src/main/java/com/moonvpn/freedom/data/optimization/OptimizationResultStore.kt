package com.moonvpn.freedom.data.optimization

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object OptimizationResultStore {

    private val _summary =
        MutableStateFlow<OptimizationSummary?>(null)

    val summary: StateFlow<OptimizationSummary?> =
        _summary.asStateFlow()

    fun update(
        report: OptimizationReport
    ) {
        _summary.value =
            OptimizationSummaryMapper.map(report)
    }

    fun clear() {
        _summary.value = null
    }
}