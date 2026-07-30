package com.moonvpn.freedom.data.optimization

object OptimizationSummaryMapper {

    fun map(
        report: OptimizationReport
    ): OptimizationSummary {

        val selected =
            when (report.pathSelection.selectedPath) {
                com.moonvpn.freedom.data.network.ConnectionPath.DIRECT ->
                    report.directTest

                com.moonvpn.freedom.data.network.ConnectionPath.RELAY ->
                    report.relayTest?.clientToRelay

                null -> null
            }

        return OptimizationSummary(
            selectedPath =
                report.pathSelection.selectedPath,

            averageLatencyMs =
                selected?.averageLatencyMs,

            jitterMs =
                selected?.jitterMs,

            packetLossPercent =
                selected?.packetLossPercent,

            serverReady =
                report.serverInspection.reachable
        )
    }
}