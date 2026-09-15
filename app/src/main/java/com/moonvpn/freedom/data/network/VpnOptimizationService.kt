package com.moonvpn.freedom.data.network

import android.content.Context
import com.moonvpn.freedom.data.license.LicenseRepository
import com.moonvpn.freedom.data.optimization.OptimizationActionFactory
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

class VpnOptimizationService(
    context: Context,
    exitServer: ServerConnectionInfo,
    budget: VpnTransferBudget = VpnTransferBudget.STANDARD,
    private val lifecycle: VpnOptimizationLifecycle? = null
) {
    private val vpn = VpnBenchmarkRunner(context.applicationContext, exitServer, budget)
    suspend fun optimize(
        server: ServerConnectionInfo,
        rounds: Int = 5,
        onStage: suspend (String) -> Unit = {}
    ): OptimizationWorkflowResult = withContext(Dispatchers.IO) {
        check(LicenseRepository.isPlus()) { "Plus is required for VPN optimization." }
        val journal = OptimizationRunJournal(server)
        var measurement = 0
        var logged = true
        val pendingJournal = mutableListOf<Pair<String, NetworkBenchmarkResult?>>()
        val runner = BenchmarkRunner(measurement = { target, count ->
            onStage("VPN transfer measurement ${measurement + 1}")
            vpn.run(target, count).also {
                measurement++
                val stage = "MEASUREMENT_$measurement"
                if (lifecycle == null) {
                    logged = journal.record(stage, it) && logged
                } else {
                    pendingJournal += stage to it
                }
            }
        })
        try {
            val reconnectAwareLifecycle = lifecycle?.let { requested ->
                VpnOptimizationLifecycle(
                    beforeServerChange = requested.beforeServerChange,
                    afterServerChange = {
                        requested.afterServerChange()
                        vpn.resetConnectionIdentity()
                    }
                )
            }
            val assessment = if (reconnectAwareLifecycle == null) {
                onStage("server inspection")
                TcpOptimizationAdvisor().assess(server)
            } else {
                onStage("direct SSH server inspection")
                reconnectAwareLifecycle.beforeServerChange()
                try {
                    try {
                        TcpOptimizationAdvisor().assess(server)
                    } catch (error: Exception) {
                        throw IllegalStateException(
                            "Direct SSH server-inspection stage failed: ${stageReason(error)}", error)
                    }
                } finally {
                    withContext(NonCancellable) {
                        reconnectAwareLifecycle.afterServerChange()
                    }
                }
            }
            val action = OptimizationActionFactory.fromRecommendation(assessment.recommendation)
            onStage("VPN baseline and safe comparison")
            val report = OptimizationWorkflow(benchmarkRunner = runner, confirmImprovement = true,
                lifecycle = reconnectAwareLifecycle)
                .execute(server, action, rounds)
            val final = if (reconnectAwareLifecycle == null) {
                onStage("final server inspection")
                logged = journal.record(if (report.tuning == null) "NO_CHANGE" else report.decision.name,
                    report.afterBenchmark ?: report.beforeBenchmark) && logged
                TcpOptimizationInspector().inspect(server)
            } else {
                onStage("direct SSH final inspection")
                reconnectAwareLifecycle.beforeServerChange()
                try {
                    pendingJournal.forEach { (stage, benchmark) ->
                        logged = journal.record(stage, benchmark) && logged
                    }
                    logged = journal.record(if (report.tuning == null) "NO_CHANGE" else report.decision.name,
                        report.afterBenchmark ?: report.beforeBenchmark) && logged
                    try {
                        TcpOptimizationInspector().inspect(server)
                    } catch (error: Exception) {
                        throw IllegalStateException(
                            "Direct SSH final-inspection stage failed: ${stageReason(error)}", error)
                    }
                } finally {
                    withContext(NonCancellable) {
                        reconnectAwareLifecycle.afterServerChange()
                    }
                }
            }
            report.copy(message = report.message +
                "\nFinal TCP: ${final.currentCongestionControl} | QDisc: ${final.currentQdisc}" +
                if (logged) "\nServer test log saved." else
                    "\nWarning: server test log could not be saved.")
        } catch (error: Exception) {
            if (lifecycle == null) {
                withContext(NonCancellable) {
                    runCatching { journal.record(if (error is CancellationException) "CANCELLED" else "FAILED") }
                }
            }
            throw error
        }
    }

    private fun stageReason(error: Throwable): String =
        generateSequence(error) { it.cause }.mapNotNull { it.message?.trim() }
            .firstOrNull { it.isNotBlank() }?.replace(Regex("[\\r\\n\\t]"), " ")
            ?.take(160) ?: error::class.java.simpleName
}
