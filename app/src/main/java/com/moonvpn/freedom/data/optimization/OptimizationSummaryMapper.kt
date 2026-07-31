package com.moonvpn.freedom.data.optimization

import com.moonvpn.freedom.data.network.ConnectionPath
import com.moonvpn.freedom.data.network.OptimizationDecision

object OptimizationSummaryMapper {

    fun map(report: OptimizationReport): OptimizationSummary {
        val selected =
            when (report.pathSelection.selectedPath) {
                ConnectionPath.DIRECT -> report.directTest
                ConnectionPath.RELAY ->
                    report.relayTest?.clientToRelay
                        ?: report.directTest
            }

        val ready =
            report.serverInspection.reachable &&
                selected.reachable

        return OptimizationSummary(
            decision =
                if (ready) {
                    OptimizationDecision.KEEP
                } else {
                    OptimizationDecision.INCONCLUSIVE
                },
            beforeScore = selected.score.score,
            afterScore = null,
            latencyChangePercent = null,
            jitterChangePercent = null,
            packetLossChangePercent = null,
            message =
                if (ready) {
                    "Server and selected network path are reachable."
                } else {
                    "Server or selected network path is not ready."
                }
        )
    }
}
