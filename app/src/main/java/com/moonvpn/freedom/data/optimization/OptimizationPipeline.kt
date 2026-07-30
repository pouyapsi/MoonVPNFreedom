package com.moonvpn.freedom.data.optimization

import com.moonvpn.freedom.data.network.NetworkInspector
import com.moonvpn.freedom.data.network.NetworkQualityTester
import com.moonvpn.freedom.data.network.PathSelector
import com.moonvpn.freedom.data.relay.RelayEvaluationService
import com.moonvpn.freedom.data.relay.RelayPathReport
import com.moonvpn.freedom.data.server.RelayConnectionInfo
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.data.server.ServerInspectionService
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

class OptimizationPipeline(
    private val serverInspectionService: ServerInspectionService =
        ServerInspectionService(),
    private val networkInspector: NetworkInspector =
        NetworkInspector(),
    private val qualityTester: NetworkQualityTester =
        NetworkQualityTester(),
    private val relayEvaluationService: RelayEvaluationService =
        RelayEvaluationService(),
    private val pathSelector: PathSelector =
        PathSelector()
) {

    fun run(
        server: ServerConnectionInfo,
        relay: RelayConnectionInfo? = null
    ): Flow<OptimizationProgress> = flow {

        emit(
            OptimizationProgress(
                stage = OptimizationStage.SERVER_INSPECTION,
                message = "Inspecting server..."
            )
        )

        val serverInspection =
            serverInspectionService.inspect(server)

        if (!serverInspection.reachable) {
            emit(
                OptimizationProgress(
                    stage = OptimizationStage.SERVER_INSPECTION,
                    message = "Server inspection failed.",
                    completed = true
                )
            )
            return@flow
        }

        emit(
            OptimizationProgress(
                stage = OptimizationStage.NETWORK_INSPECTION,
                message = "Inspecting network capabilities..."
            )
        )

        val networkInspection =
            networkInspector.inspect(server)

        emit(
            OptimizationProgress(
                stage = OptimizationStage.DIRECT_TEST,
                message = "Testing direct connection..."
            )
        )

        val direct =
            qualityTester.test(
                host = server.host,
                port = server.port
            )

        var relayReport: RelayPathReport? = null

        if (relay != null) {

            emit(
                OptimizationProgress(
                    stage = OptimizationStage.RELAY_TEST,
                    message = "Testing relay path..."
                )
            )

            relayReport =
                relayEvaluationService.evaluate(
                    relay = relay,
                    server = server
                )
        }

        val relayQuality =
            relayReport?.let { report ->

                if (
                    report.clientToRelay.reachable &&
                    report.relayToServer.reachable
                ) {
                    report.clientToRelay
                } else {
                    null
                }
            }

        emit(
            OptimizationProgress(
                stage = OptimizationStage.DECISION,
                message = "Selecting connection path..."
            )
        )

        val selection =
            pathSelector.select(
                direct = direct,
                relay = relayQuality
            )

        val report =
            OptimizationReport(
                serverInspection = serverInspection,
                networkCapabilities =
                    networkInspection.capabilities,
                directTest = direct,
                relayTest = relayReport,
                pathSelection = selection
            )

        OptimizationReportStore.save(report)
OptimizationResultStore.update(report)

        emit(
            OptimizationProgress(
                stage = OptimizationStage.DECISION,
                message =
                    "Selected path: ${selection.selectedPath}",
                completed = true
            )
        )
    }
}