package com.moonvpn.freedom.data.network

import com.moonvpn.freedom.data.server.ServerConnectionInfo

data class TcpTuningRollbackResult(
    val success: Boolean,
    val message: String
)

class TcpTuningRollbackService(
    private val executor: SshCommandExecutor =
        SshCommandExecutor()
) {

    suspend fun rollback(
        server: ServerConnectionInfo,
        snapshot: TcpTuningSnapshot
    ): TcpTuningRollbackResult {

        val congestion =
            snapshot.congestionControl
                ?.takeIf { isSafeToken(it) }

        val qdisc =
            snapshot.qdisc
                ?.takeIf { isSafeToken(it) }

        if (congestion == null && qdisc == null) {
            return TcpTuningRollbackResult(
                success = false,
                message =
                    "Rollback snapshot does not contain valid settings."
            )
        }

        val commands =
            buildList {

                if (qdisc != null) {
                    add(
                        "sysctl -w net.core.default_qdisc=$qdisc"
                    )
                }

                if (congestion != null) {
                    add(
                        "sysctl -w net.ipv4.tcp_congestion_control=$congestion"
                    )
                }
            }

        val result =
            executor.executeDetailed(
                server = server,
                command =
                    """
                    set -e
                    ${commands.joinToString("\n")}
                    """.trimIndent()
            )

        return TcpTuningRollbackResult(
            success = result.success,
            message =
                if (result.success) {
                    "Previous TCP settings restored."
                } else {
                    result.error
                        ?: result.stderr
                        .ifBlank {
                            "Rollback failed."
                        }
                }
        )
    }

    private fun isSafeToken(
        value: String
    ): Boolean {
        return value.matches(
            Regex("[a-zA-Z0-9_.-]{1,64}")
        )
    }
}