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
        OptimizationDecisionEngine(),
    private val rollbackService: TcpTuningRollbackService =
        TcpTuningRollbackService()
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

        val rollback = if (decision == OptimizationDecision.ROLLBACK) {
            tuning.snapshot?.let { rollbackService.rollback(server, it) }
        } else {
            null
        }

        val finalDecision = if (decision == OptimizationDecision.ROLLBACK && rollback?.success != true) {
            OptimizationDecision.INCONCLUSIVE
        } else {
            decision
        }

        return OptimizationWorkflowResult(
            beforeBenchmark = before,
            tuning = tuning,
            afterBenchmark = after,
            comparison = comparison,
            decision = finalDecision,
            message =
                when (finalDecision) {
                    OptimizationDecision.KEEP ->
                        "Optimization improved network quality."

                    OptimizationDecision.ROLLBACK ->
                        "Optimization reduced network quality, so the previous settings were restored."

                    OptimizationDecision.INCONCLUSIVE ->
                        rollback?.message ?: "The result was inconclusive."
                }
        )
    }
}
