package com.moonvpn.freedom.data.network

import com.moonvpn.freedom.data.optimization.OptimizationAction
import com.moonvpn.freedom.data.optimization.OptimizationActionType
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import kotlinx.coroutines.CancellationException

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
        TcpTuningRollbackService(),
    private val confirmImprovement: Boolean = false,
    private val lifecycle: VpnOptimizationLifecycle? = null
) {

    suspend fun execute(
        server: ServerConnectionInfo,
        action: OptimizationAction,
        rounds: Int = 3
    ): OptimizationWorkflowResult {

        var before = try {
            benchmarkRunner.run(server = server, rounds = rounds)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (!VpnProbeRetry.isRecoverable(error)) throw error
            return OptimizationWorkflowResult(
                beforeBenchmark = NetworkBenchmark().calculate(emptyList()),
                tuning = null,
                afterBenchmark = null,
                comparison = null,
                decision = OptimizationDecision.INCONCLUSIVE,
                message = "VPN baseline transfer timed out; server settings were not changed. Retry on a steadier network."
            )
        }
        if (lifecycle != null && !BenchmarkEvidencePolicy.reliable(before)) {
            val samples = before.samples.toMutableList()
            for (attempt in 0 until 2) {
                kotlinx.coroutines.delay(750)
                samples += benchmarkRunner.run(server = server, rounds = rounds).samples
                before = NetworkBenchmark().calculate(samples)
                if (BenchmarkEvidencePolicy.reliable(before)) break
            }
        }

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
                message = "Existing TCP/queue settings were retained; this was a measurement only, not an improvement."
            )
        }

        if (!BenchmarkEvidencePolicy.reliable(before)) {
            return OptimizationWorkflowResult(
                beforeBenchmark = before, tuning = null, afterBenchmark = null,
                comparison = null, decision = OptimizationDecision.INCONCLUSIVE,
                message = "Baseline transfer measurements were incomplete or unstable. Network settings were not changed."
            )
        }
        val tuning = applyWhileVpnIsOffline(server, action)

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
            try {
                OptimizationConfirmation.measure(benchmarkRunner, server, rounds, before, confirmImprovement)
            } catch (error: Exception) {
                val recovery = kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                    tuning.snapshot?.let { rollbackWhileVpnIsOffline(server, it) }
                }
                if (recovery?.success != true && error !is kotlinx.coroutines.CancellationException) {
                    throw IllegalStateException("The measurement failed and restoring the prior settings could not be verified. Check the server before retrying.", error)
                }
                throw error
            }

        val comparison =
            comparisonEngine.compare(
                before = before,
                after = after
            )

        val decision =
            decisionEngine.decide(
                comparison
            )

        val rollback = if (decision != OptimizationDecision.KEEP) {
            tuning.snapshot?.let { rollbackWhileVpnIsOffline(server, it) }
        } else {
            null
        }

        val finalDecision = if (decision != OptimizationDecision.KEEP && rollback?.success != true) {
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
                        "Repeated transfer/latency measurements improved. Tested settings were kept; improvement on other routes is not guaranteed."

                    OptimizationDecision.ROLLBACK ->
                        "Optimization reduced network quality, so the previous settings were restored."

                    OptimizationDecision.INCONCLUSIVE ->
                        if (rollback?.success == true) {
                            "Measurements did not prove a stable improvement. Previous settings were restored."
                        } else rollback?.message ?: "The result was inconclusive."
                }
        )
    }

    private suspend fun applyWhileVpnIsOffline(
        server: ServerConnectionInfo,
        action: OptimizationAction
    ): TcpTuningWorkflowResult {
        val activeLifecycle = lifecycle
            ?: return tuningWorkflow.execute(server, action)
        activeLifecycle.beforeServerChange()
        val result = try {
            tuningWorkflow.execute(server, action)
        } catch (error: Throwable) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                runCatching { activeLifecycle.afterServerChange() }
            }
            throw error
        }
        try {
            activeLifecycle.afterServerChange()
        } catch (reconnectError: Throwable) {
            val restored = kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                result.snapshot?.let { rollbackService.rollback(server, it) }
            }
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                runCatching { activeLifecycle.afterServerChange() }
            }
            if (restored?.success == true) {
                throw IllegalStateException(
                    "VPN reconnection failed after the server trial; previous settings were restored.",
                    reconnectError
                )
            }
            throw IllegalStateException(
                "VPN reconnection failed and restoring the previous server settings could not be verified.",
                reconnectError
            )
        }
        return result
    }

    private suspend fun rollbackWhileVpnIsOffline(
        server: ServerConnectionInfo,
        snapshot: TcpTuningSnapshot
    ): TcpTuningRollbackResult {
        val activeLifecycle = lifecycle ?: return rollbackService.rollback(server, snapshot)
        activeLifecycle.beforeServerChange()
        return try {
            rollbackService.rollback(server, snapshot)
        } finally {
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                activeLifecycle.afterServerChange()
            }
        }
    }
}
