package com.moonvpn.freedom.data.network

import com.moonvpn.freedom.data.optimization.OptimizationAction
import com.moonvpn.freedom.data.server.ServerConnectionInfo

class TcpOptimizationCoordinator(
    private val advisorService: TcpOptimizationAdvisorService =
        TcpOptimizationAdvisorService(),
    private val decisionService: TcpOptimizationDecisionService =
        TcpOptimizationDecisionService(),
    private val repository: TcpOptimizationRepository =
        TcpOptimizationRepositoryProvider.repository
) {

    suspend fun analyze(
        server: ServerConnectionInfo
    ): TcpOptimizationDecision {

        val actions =
            advisorService.analyze(server)

        return decisionService.create(actions)
    }

    fun apply(
        server: ServerConnectionInfo,
        action: OptimizationAction,
        approval: TcpOptimizationApproval
    ) {

        if (!approval.approved) {
            return
        }

        repository.apply(
            server = server,
            action = action
        )
    }
}