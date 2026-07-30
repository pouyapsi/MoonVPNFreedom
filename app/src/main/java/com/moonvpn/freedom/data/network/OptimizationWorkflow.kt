package com.moonvpn.freedom.data.network

import com.moonvpn.freedom.data.optimization.OptimizationAction
import com.moonvpn.freedom.data.optimization.OptimizationActionType
import com.moonvpn.freedom.data.server.ServerConnectionInfo

class OptimizationWorkflow(
    private val benchmarkRunner: BenchmarkRunner =
        BenchmarkRunner(),
    private val tuningWorkflow: TcpTuningWorkflow =
        TcpTuningWorkflow(),
    private val comparisonEngine: OptimizationComparisonEngine =
        OptimizationComparisonEngine(),
    private val decisionEngine: OptimizationDecisionEngine =
        OptimizationDecisionEngine()
) {

    suspend fun execute(
        server: ServerConnectionInfo,
        action: OptimizationAction,
        rounds: Int = 3
    ): OptimizationWorkflowResult {

        val before =
            benchmarkRunner.run(
                server = server,
                rounds = rounds
            )

        if (
            action.type ==
            OptimizationActionType.NO_CHANGE
        ) {
            return OptimizationWorkflowResult(
                beforeBenchmark = before,
                tuning = null,
                afterBenchmark = before,
                comparison = null,
                decision = OptimizationDecision.KEEP,
                message = "No optimization was required."
            )
        }

        val tuning =
            tuningWorkflow.execute(
                server = server,
                action = action
            )

        if (!tuning.verified) {
            return OptimizationWorkflowResult(
                beforeBenchmark = before,
                tuning = tuning,
                afterBenchmark = null,
                comparison = null,
                decision =
                    if (tuning.rolledBack) {
                        OptimizationDecision.ROLLBACK
                    } else {
                        OptimizationDecision.INCONCLUSIVE
                    },
                message = tuning.message
            )
        }

        val after =
            benchmarkRunner.run(
                server = server,
                rounds = rounds
            )

        val comparison =
            comparisonEngine.compare(
                before = before,
                after = after
            )

        val decision =
            decisionEngine.decide(
                comparison
            )

        return OptimizationWorkflowResult(
            beforeBenchmark = before,
            tuning = tuning,
            afterBenchmark = after,
            comparison = comparison,
            decision = decision,
            message =
                when (decision) {
                    OptimizationDecision.KEEP ->
                        "Optimization improved network quality."

                    OptimizationDecision.ROLLBACK ->
                        "Optimization reduced network quality."

                    OptimizationDecision.INCONCLUSIVE ->
                        "The result was inconclusive."
                }
        )
    }
}