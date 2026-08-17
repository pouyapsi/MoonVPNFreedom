package com.moonvpn.freedom.data.network

import com.moonvpn.freedom.data.optimization.OptimizationAction

class TcpOptimizationDecisionService {

    fun create(
        actions: List<OptimizationAction>
    ): TcpOptimizationDecision {

        val changes =
            actions.filter {
                it.type !=
                    com.moonvpn.freedom.data.optimization.OptimizationActionType.NO_CHANGE
            }

        return TcpOptimizationDecision(
            actions = actions,
            requiresUserConfirmation = changes.isNotEmpty(),
            message = if (changes.isEmpty()) {
                "No TCP changes are recommended."
            } else {
                "${changes.size} TCP optimization change(s) recommended."
            }
        )
    }
}