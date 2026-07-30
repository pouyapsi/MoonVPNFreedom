package com.moonvpn.freedom.data.optimization

import com.moonvpn.freedom.data.network.OptimizationAdvisor
import com.moonvpn.freedom.data.network.OptimizationWorkflow
import com.moonvpn.freedom.data.network.OptimizationWorkflowResult
import com.moonvpn.freedom.data.server.ServerConnectionInfo

class OptimizationService(
    private val advisor: OptimizationAdvisor =
        OptimizationAdvisor(),
    private val workflow: OptimizationWorkflow =
        OptimizationWorkflow()
) {

    suspend fun optimize(
        server: ServerConnectionInfo,
        rounds: Int = 3
    ): OptimizationWorkflowResult {

        val assessment =
            advisor.assess(server)

        val action =
            OptimizationActionFactory
                .fromRecommendation(
                    assessment.recommendation
                )

        return workflow.execute(
            server = server,
            action = action,
            rounds = rounds
        )
    }
}