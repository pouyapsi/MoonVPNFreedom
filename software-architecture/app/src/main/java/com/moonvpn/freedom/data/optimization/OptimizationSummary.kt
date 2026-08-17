package com.moonvpn.freedom.data.optimization

import com.moonvpn.freedom.data.network.OptimizationDecision
import com.moonvpn.freedom.data.network.OptimizationWorkflowResult

data class OptimizationSummary(
    val decision: OptimizationDecision,
    val beforeScore: Double,
    val afterScore: Double?,
    val latencyChangePercent: Double?,
    val jitterChangePercent: Double?,
    val packetLossChangePercent: Double?,
    val message: String
)

object OptimizationSummaryFactory {

    fun create(
        result: OptimizationWorkflowResult
    ): OptimizationSummary {

        val comparison =
            result.comparison

        return OptimizationSummary(
            decision = result.decision,
            beforeScore =
                result.beforeBenchmark.score,
            afterScore =
                result.afterBenchmark?.score,
            latencyChangePercent =
                comparison?.latencyChangePercent,
            jitterChangePercent =
                comparison?.jitterChangePercent,
            packetLossChangePercent =
                comparison?.packetLossChangePercent,
            message = result.message
        )
    }
}