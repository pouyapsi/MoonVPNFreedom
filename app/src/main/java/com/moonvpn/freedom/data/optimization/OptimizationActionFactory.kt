package com.moonvpn.freedom.data.optimization

import com.moonvpn.freedom.data.network.TcpOptimizationRecommendation
import com.moonvpn.freedom.data.network.TcpOptimizationRecommendationType

object OptimizationActionFactory {

    fun fromRecommendation(
        recommendation: TcpOptimizationRecommendation
    ): OptimizationAction {

        return OptimizationAction(
            type = when (recommendation.type) {
                TcpOptimizationRecommendationType.NO_CHANGE ->
                    OptimizationActionType.NO_CHANGE

                TcpOptimizationRecommendationType.ENABLE_BBR ->
                    OptimizationActionType.ENABLE_BBR

                TcpOptimizationRecommendationType.SET_FQ_QDISC ->
                    OptimizationActionType.SET_FQ_QDISC

                TcpOptimizationRecommendationType.ENABLE_BBR_AND_FQ ->
                    OptimizationActionType.ENABLE_BBR_AND_FQ

                TcpOptimizationRecommendationType.MANUAL_REVIEW ->
                    OptimizationActionType.NO_CHANGE
            },
            reason = recommendation.reason
        )
    }
}