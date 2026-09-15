package com.moonvpn.freedom.data.optimization

import com.moonvpn.freedom.data.network.TcpOptimizationAdvisor
import com.moonvpn.freedom.data.network.OptimizationWorkflow
import com.moonvpn.freedom.data.network.OptimizationWorkflowResult
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class OptimizationService(
    private val advisor: TcpOptimizationAdvisor =
        TcpOptimizationAdvisor(),
    private val workflow: OptimizationWorkflow =
        OptimizationWorkflow()
) {

    suspend fun optimize(
        server: ServerConnectionInfo,
        rounds: Int = 3
    ): OptimizationWorkflowResult = withContext(Dispatchers.IO) {

        val assessment =
            advisor.assess(server)

        val action =
            OptimizationActionFactory
                .fromRecommendation(
                    assessment.recommendation
                )

        workflow.execute(
            server = server,
            action = action,
            rounds = rounds
        )
    }
}
