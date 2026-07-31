package com.moonvpn.freedom.data.network

import com.moonvpn.freedom.data.optimization.OptimizationAction
import com.moonvpn.freedom.data.optimization.OptimizationActionType
import com.moonvpn.freedom.data.server.ServerConnectionInfo

class TcpTuningExecutor(
    private val applier: TcpTuningApplier =
        TcpTuningApplier(),
    private val verifier: TcpTuningVerifier =
        TcpTuningVerifier()
) {

    suspend fun execute(
        server: ServerConnectionInfo,
        action: OptimizationAction,
        context: TcpTuningExecutionContext? = null
    ): TcpTuningExecutionResult {

        if (action.type == OptimizationActionType.NO_CHANGE) {
            return TcpTuningExecutionResult(
                applied = false,
                verified = true,
                rolledBack = false,
                message = "No TCP change required."
            )
        }

        val applyResult =
            applier.apply(
                server = server,
                action = action
            )

        if (!applyResult.success) {
            return TcpTuningExecutionResult(
                applied = false,
                verified = false,
                rolledBack = false,
                message = applyResult.message
            )
        }

        val expectedBbr =
            if (
                action.type ==
                OptimizationActionType.ENABLE_BBR
            ) {
                true
            } else {
                action.type ==
                    OptimizationActionType.ENABLE_BBR_AND_FQ
            }

        val expectedFq =
            if (
                action.type ==
                OptimizationActionType.SET_FQ_QDISC
            ) {
                true
            } else {
                action.type ==
                    OptimizationActionType.ENABLE_BBR_AND_FQ
            }

        val verification =
            verifier.verify(
                server = server,
                expectedBbr = expectedBbr,
                expectedFq = expectedFq
            )

        return TcpTuningExecutionResult(
            applied = true,
            verified = verification.verified,
            rolledBack = false,
            message = verification.message
        )
    }
}
