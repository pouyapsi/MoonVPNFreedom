package com.moonvpn.freedom.data.optimization

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object OptimizationReportStore {

    private val _report =
        MutableStateFlow<OptimizationReport?>(null)

    val report: StateFlow<OptimizationReport?> =
        _report.asStateFlow()

    fun save(
        report: OptimizationReport
    ) {
        _report.value = report
    }

    fun clear() {
        _report.value = null
    }
}