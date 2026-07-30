package com.moonvpn.freedom.data.network

import com.moonvpn.freedom.data.optimization.OptimizationAction
import com.moonvpn.freedom.data.optimization.OptimizationActionType
import com.moonvpn.freedom.data.server.ServerConnectionInfo

class TcpTuningApplier(
    private val executor: SshCommandExecutor =
        SshCommandExecutor(),
    private val inspector: TcpOptimizationInspector =
        TcpOptimizationInspector()
) {

    suspend fun apply(
        server: ServerConnectionInfo,
        action: OptimizationAction
    ): TcpTuningApplyResult {

        val current =
            inspector.inspect(server)

        val command =
            when (action.type) {

                OptimizationActionType.ENABLE_BBR ->
                    """
                    set -e
                    sysctl -w net.ipv4.tcp_congestion_control=bbr
                    """.trimIndent()

                OptimizationActionType.SET_FQ_QDISC ->
                    """
                    set -e
                    sysctl -w net.core.default_qdisc=fq
                    """.trimIndent()

                OptimizationActionType.ENABLE_BBR_AND_FQ ->
                    """
                    set -e
                    sysctl -w net.core.default_qdisc=fq
                    sysctl -w net.ipv4.tcp_congestion_control=bbr
                    """.trimIndent()

                OptimizationActionType.NO_CHANGE ->
                    "true"
            }

        val result =
            executor.executeDetailed(
                server = server,
                command = command
            )

        return TcpTuningApplyResult(
            success = result.success,
            message =
                if (result.success) {
                    "TCP tuning applied."
                } else {
                    result.error
                        ?: result.stderr
                        .ifBlank { "TCP tuning failed." }
                },
            previousCongestionControl =
                current.currentCongestionControl,
            previousQdisc =
                current.currentQdisc
        )
    }
}