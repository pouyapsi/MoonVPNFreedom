package com.moonvpn.freedom.data.network

import com.moonvpn.freedom.data.optimization.OptimizationAction
import com.moonvpn.freedom.data.optimization.OptimizationActionType
import com.moonvpn.freedom.data.server.ServerConnectionInfo

class TcpTuningWorkflow(
    private val snapshotService: TcpTuningSnapshotService =
        TcpTuningSnapshotService(),
    private val applier: TcpTuningApplier =
        TcpTuningApplier(),
    private val verifier: TcpTuningVerifier =
        TcpTuningVerifier(),
    private val rollbackService: TcpTuningRollbackService =
        TcpTuningRollbackService()
) {

    suspend fun execute(
        server: ServerConnectionInfo,
        action: OptimizationAction
    ): TcpTuningWorkflowResult {

        if (
            action.type ==
            OptimizationActionType.NO_CHANGE
        ) {
            return TcpTuningWorkflowResult(
                applied = false,
                verified = true,
                rolledBack = false,
                snapshot = null,
                applyResult = null,
                verification = null,
                message = "No TCP changes required."
            )
        }

        val snapshot =
            snapshotService.capture(server)

        try {
            val apply =
                applier.apply(
                    server = server,
                    action = action
                )

            if (!apply.success) {
                val rollback = rollbackService.rollback(server, snapshot)
                return TcpTuningWorkflowResult(
                    applied = false,
                    verified = false,
                    rolledBack = rollback.success,
                    snapshot = snapshot,
                    applyResult = apply,
                    verification = null,
                    message = apply.message + "\n" + rollback.message
                )
            }

            val expectsBbr =
                action.type ==
                    OptimizationActionType.ENABLE_BBR ||
                action.type ==
                    OptimizationActionType.ENABLE_BBR_AND_FQ

            val expectsFq =
                action.type ==
                    OptimizationActionType.SET_FQ_QDISC ||
                action.type ==
                    OptimizationActionType.ENABLE_BBR_AND_FQ

            val verification =
                verifier.verify(
                    server = server,
                    expectedBbr = expectsBbr,
                    expectedFq = expectsFq
                )

            if (verification.verified) {
                return TcpTuningWorkflowResult(
                    applied = true,
                    verified = true,
                    rolledBack = false,
                    snapshot = snapshot,
                    applyResult = apply,
                    verification = verification,
                    message =
                        "TCP optimization applied and verified."
                )
            }

            val rollback =
                rollbackService.rollback(
                    server = server,
                    snapshot = snapshot
                )

            return TcpTuningWorkflowResult(
                applied = true,
                verified = false,
                rolledBack = rollback.success,
                snapshot = snapshot,
                applyResult = apply,
                verification = verification,
                message =
                    if (rollback.success) {
                        "Verification failed. Previous settings restored."
                    } else {
                        "Verification failed and automatic rollback failed."
                    }
            )
        } catch (error: Exception) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                rollbackService.rollback(server, snapshot)
            }
            throw error
        }
    }
}
