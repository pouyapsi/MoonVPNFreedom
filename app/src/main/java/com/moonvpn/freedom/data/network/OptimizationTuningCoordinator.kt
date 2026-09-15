package com.moonvpn.freedom.data.network

import com.moonvpn.freedom.data.optimization.OptimizationAction
import com.moonvpn.freedom.data.server.ServerConnectionInfo

class OptimizationTuningCoordinator(
    private val benchmarkService:
        OptimizationBenchmarkService =
        OptimizationBenchmarkService(),

    private val snapshotService:
        TcpTuningSnapshotService =
        TcpTuningSnapshotService(),

    private val executor:
        TcpTuningExecutor =
        TcpTuningExecutor(),

    private val rollbackService:
        TcpTuningRollbackService =
        TcpTuningRollbackService(),

    private val comparator:
        BenchmarkComparator =
        BenchmarkComparator()
) {

    suspend fun execute(
        server: ServerConnectionInfo,
        action: OptimizationAction
    ): OptimizationTuningResult {

        return try {

            OptimizationTuningStore.update(
                OptimizationTuningState(
                    running = true,
                    stage =
                        OptimizationTuningStage.BASELINE
                )
            )

            // One snapshot for the entire operation.
            val snapshot =
                snapshotService.capture(server)

            val before =
                benchmarkService.measure(
                    server = server,
                    rounds = BENCHMARK_ROUNDS
                )

            OptimizationBenchmarkStore.saveBefore(
                before
            )

            OptimizationTuningStore.update(
                OptimizationTuningState(
                    running = true,
                    stage =
                        OptimizationTuningStage.APPLYING
                )
            )

            val context =
                TcpTuningExecutionContext(
                    snapshot = snapshot
                )

            val applied =
                executor.execute(
                    server = server,
                    action = action,
                    context = context
                )

            if (!applied.applied) {
                return finish(
                    OptimizationTuningResult(
                        success = false,
                        kept = false,
                        rolledBack = false,
                        before = before,
                        after = null,
                        comparison = null,
                        message = applied.message
                    )
                )
            }

            if (!applied.verified) {

                OptimizationTuningStore.update(
                    OptimizationTuningState(
                        running = true,
                        stage =
                            OptimizationTuningStage.ROLLBACK
                    )
                )

                val rollback =
                    rollbackService.rollback(
                        server = server,
                        snapshot = snapshot
                    )

                return finish(
                    OptimizationTuningResult(
                        success = rollback.success,
                        kept = false,
                        rolledBack =
                            rollback.success,
                        before = before,
                        after = null,
                        comparison = null,
                        message =
                            if (rollback.success) {
                                "Verification failed. Previous settings restored."
                            } else {
                                "Verification failed and rollback failed."
                            }
                    )
                )
            }

            OptimizationTuningStore.update(
                OptimizationTuningState(
                    running = true,
                    stage =
                        OptimizationTuningStage.BENCHMARKING
                )
            )

            val after =
                benchmarkService.measure(
                    server = server,
                    rounds = BENCHMARK_ROUNDS
                )

            OptimizationBenchmarkStore.saveAfter(
                after
            )

            OptimizationTuningStore.update(
                OptimizationTuningState(
                    running = true,
                    stage =
                        OptimizationTuningStage.COMPARING
                )
            )

            val comparison =
                comparator.compare(
                    before = before,
                    after = after
                )

            OptimizationBenchmarkStore.saveComparison(
                comparison
            )

            if (comparison.overallImproved) {

                return finish(
                    OptimizationTuningResult(
                        success = true,
                        kept = true,
                        rolledBack = false,
                        before = before,
                        after = after,
                        comparison = comparison,
                        message =
                            "Optimization improved network quality."
                    )
                )
            }

            OptimizationTuningStore.update(
                OptimizationTuningState(
                    running = true,
                    stage =
                        OptimizationTuningStage.ROLLBACK
                )
            )

            val rollback =
                rollbackService.rollback(
                    server = server,
                    snapshot = snapshot
                )

            finish(
                OptimizationTuningResult(
                    success = rollback.success,
                    kept = false,
                    rolledBack = rollback.success,
                    before = before,
                    after = after,
                    comparison = comparison,
                    message =
                        if (rollback.success) {
                            "Optimization did not improve quality. Previous settings restored."
                        } else {
                            "Optimization did not improve quality and rollback failed."
                        }
                )
            )

        } catch (e: Exception) {

            OptimizationTuningStore.update(
                OptimizationTuningState(
                    running = false,
                    stage =
                        OptimizationTuningStage.COMPLETED,
                    error =
                        e.message ?: "Optimization failed."
                )
            )

            throw e
        }
    }

    private fun finish(
        result: OptimizationTuningResult
    ): OptimizationTuningResult {

        OptimizationTuningStore.update(
            OptimizationTuningState(
                running = false,
                stage =
                    OptimizationTuningStage.COMPLETED,
                result = result
            )
        )

        return result
    }

    private companion object {
        const val BENCHMARK_ROUNDS = 5
    }
}
