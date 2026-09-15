package com.moonvpn.freedom.data.network

import com.moonvpn.freedom.data.optimization.OptimizationAction
import com.moonvpn.freedom.data.optimization.OptimizationActionType

class TcpTuningAdvisor {

    fun advise(
        status: TcpTuningStatus
    ): List<OptimizationAction> {

        val actions = mutableListOf<OptimizationAction>()

        val bbrAvailable =
            "bbr" in status.availableAlgorithms

        if (
            bbrAvailable &&
            status.congestionControl != "bbr"
        ) {
            actions += OptimizationAction(
                type = OptimizationActionType.ENABLE_BBR,
                reason =
                    "BBR is available but is not currently active."
            )
        }

        if (
            bbrAvailable &&
            status.defaultQdisc != "fq"
        ) {
            actions += OptimizationAction(
                type = OptimizationActionType.SET_FQ_QDISC,
                reason =
                    "fq is commonly paired with BBR for TCP traffic."
            )
        }

        if (actions.isEmpty()) {
            actions += OptimizationAction(
                type = OptimizationActionType.NO_CHANGE,
                reason =
                    "No TCP tuning change is currently recommended."
            )
        }

        return actions
    }
}