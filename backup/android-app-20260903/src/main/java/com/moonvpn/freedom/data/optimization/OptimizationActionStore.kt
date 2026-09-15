package com.moonvpn.freedom.data.optimization

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object OptimizationActionStore {

    private val _actions =
        MutableStateFlow<List<OptimizationAction>>(emptyList())

    val actions: StateFlow<List<OptimizationAction>> =
        _actions.asStateFlow()

    fun save(actions: List<OptimizationAction>) {
        _actions.value = actions
    }

    fun clear() {
        _actions.value = emptyList()
    }
}