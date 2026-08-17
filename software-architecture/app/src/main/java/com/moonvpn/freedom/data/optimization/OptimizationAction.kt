package com.moonvpn.freedom.data.optimization

enum class OptimizationActionType {
    NO_CHANGE,
    ENABLE_BBR,
    SET_FQ_QDISC,
    ENABLE_BBR_AND_FQ
}

data class OptimizationAction(
    val type: OptimizationActionType,
    val reason: String
)