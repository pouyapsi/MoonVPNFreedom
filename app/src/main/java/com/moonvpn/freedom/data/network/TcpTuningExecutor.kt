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
        context: TcpTuningExecutionContext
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

        val expectedCongestion =
            if (
                action.type ==
                OptimizationActionType.ENABLE_BBR
            ) {
                "bbr"
            } else {
                null
            }

        val expectedQdisc =
            if (
                action.type ==
                OptimizationActionType.SET_FQ_QDISC
            ) {
                "fq"
            } else {
                null
            }

        val verification =
            verifier.verify(
                server = server,
                expectedCongestionControl =
                    expectedCongestion,
                expectedQdisc =
                    expectedQdisc
            )

        return TcpTuningExecutionResult(
            applied = true,
            verified = verification.success,
            rolledBack = false,
            message = verification.message
        )
    }
}