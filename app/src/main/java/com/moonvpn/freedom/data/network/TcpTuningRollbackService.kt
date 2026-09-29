package com.moonvpn.freedom.data.network

import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.data.ssh.SshConnectionPurpose

data class TcpTuningRollbackResult(
    val success: Boolean,
    val message: String
)

class TcpTuningRollbackService(
    private val executor: SshCommandExecutor =
        SshCommandExecutor(SshConnectionPurpose.VPN_OPTIMIZATION)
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
            }

        snapshot.activeQdiscSnapshotBase64?.let {
            if (!it.matches(Regex("[A-Za-z0-9+/=]{1,65536}"))) {
                return TcpTuningRollbackResult(false, "Invalid active queue rollback snapshot.")
            }
        }
        val activeRollback = snapshot.activeQdiscSnapshotBase64?.let {
            ActiveQdiscCommands.command("restore", it)
        }.orEmpty()
        val result =
            executor.executeDetailedAsRoot(
                server = server,
                command =
                    """
                    set -e
                    ${commands.joinToString("\n")}
                    """.trimIndent() + "\n" + activeRollback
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
