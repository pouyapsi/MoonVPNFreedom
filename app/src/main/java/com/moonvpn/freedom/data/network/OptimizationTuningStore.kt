package com.moonvpn.freedom.data.network

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object OptimizationTuningStore {

    private val _state =
        MutableStateFlow(
            OptimizationTuningState()
        )

    val state: StateFlow<OptimizationTuningState> =
        _state.asStateFlow()

    fun update(
        state: OptimizationTuningState
    ) {
        _state.value = state
    }

    fun clear() {
        _state.value =
            OptimizationTuningState()
    }
}