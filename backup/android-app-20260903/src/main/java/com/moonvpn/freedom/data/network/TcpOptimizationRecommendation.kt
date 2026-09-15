package com.moonvpn.freedom.data.network

enum class TcpOptimizationRecommendationType {
    NO_CHANGE,
    ENABLE_BBR,
    SET_FQ_QDISC,
    ENABLE_BBR_AND_FQ,
    MANUAL_REVIEW
}

data class TcpOptimizationRecommendation(
    val type: TcpOptimizationRecommendationType,
    val reason: String,
    val safeToApplyAutomatically: Boolean
)