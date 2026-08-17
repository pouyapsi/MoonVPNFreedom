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

                if (snapshot.persistentConfigExisted) {
                    val content = snapshot.persistentConfigBase64
                    if (content != null && content.matches(Regex("[A-Za-z0-9+/=]{1,65536}"))) {
                        add("printf '%s' '$content' | base64 -d > /etc/sysctl.d/99-moonvpn-optimization.conf")
                    } else {
                        return TcpTuningRollbackResult(false, "The persistent rollback snapshot is invalid.")
                    }
                } else {
                    add("rm -f /etc/sysctl.d/99-moonvpn-optimization.conf")
                }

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

                addNullableSysctl("net.ipv4.tcp_mtu_probing", snapshot.mtuProbing)
                addNullableSysctl("net.ipv4.tcp_fastopen", snapshot.tcpFastOpen)
                addNullableSysctl("net.ipv4.tcp_keepalive_time", snapshot.keepaliveTime)
                addNullableSysctl("net.ipv4.tcp_keepalive_intvl", snapshot.keepaliveInterval)
                addNullableSysctl("net.ipv4.tcp_keepalive_probes", snapshot.keepaliveProbes)
            }

        val result =
            executor.executeDetailedAsRoot(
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

    private fun MutableList<String>.addNullableSysctl(key: String, value: String?) {
        val safeValue = value?.takeIf { it.matches(Regex("[0-9]{1,10}")) } ?: return
        add("sysctl -w $key=$safeValue || true")
    }
}
