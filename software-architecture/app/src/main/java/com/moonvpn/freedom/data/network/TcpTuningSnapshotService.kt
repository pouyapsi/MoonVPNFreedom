package com.moonvpn.freedom.data.network

import com.moonvpn.freedom.data.server.ServerConnectionInfo

class TcpTuningSnapshotService(
    private val inspector: TcpOptimizationInspector =
        TcpOptimizationInspector(),
    private val executor: SshCommandExecutor =
        SshCommandExecutor()
) {

    suspend fun capture(
        server: ServerConnectionInfo
    ): TcpTuningSnapshot {

        val status =
            inspector.inspect(server)

        val persistent = executor.executeDetailedAsRoot(
            server = server,
            command = """
                if [ -f /etc/sysctl.d/99-moonvpn-optimization.conf ]; then
                    printf 'EXISTS=true\nCONTENT='
                    base64 -w0 /etc/sysctl.d/99-moonvpn-optimization.conf
                    printf '\n'
                else
                    printf 'EXISTS=false\nCONTENT=\n'
                fi
                printf 'MTU_PROBING=%s\n' "$(sysctl -n net.ipv4.tcp_mtu_probing 2>/dev/null || true)"
                printf 'TCP_FASTOPEN=%s\n' "$(sysctl -n net.ipv4.tcp_fastopen 2>/dev/null || true)"
                printf 'KEEPALIVE_TIME=%s\n' "$(sysctl -n net.ipv4.tcp_keepalive_time 2>/dev/null || true)"
                printf 'KEEPALIVE_INTERVAL=%s\n' "$(sysctl -n net.ipv4.tcp_keepalive_intvl 2>/dev/null || true)"
                printf 'KEEPALIVE_PROBES=%s\n' "$(sysctl -n net.ipv4.tcp_keepalive_probes 2>/dev/null || true)"
            """.trimIndent()
        )
        if (!persistent.success) {
            throw IllegalStateException(
                persistent.error ?: persistent.stderr.ifBlank { "Could not capture the optimization snapshot." }
            )
        }
        val values = persistent.stdout.lines().mapNotNull { line ->
            val split = line.indexOf('=')
            if (split <= 0) null else line.substring(0, split) to line.substring(split + 1)
        }.toMap()

        return TcpTuningSnapshot(
            congestionControl =
                status.currentCongestionControl,
            qdisc =
                status.currentQdisc,
            mtuProbing = values["MTU_PROBING"]?.takeIf(String::isNotBlank),
            tcpFastOpen = values["TCP_FASTOPEN"]?.takeIf(String::isNotBlank),
            keepaliveTime = values["KEEPALIVE_TIME"]?.takeIf(String::isNotBlank),
            keepaliveInterval = values["KEEPALIVE_INTERVAL"]?.takeIf(String::isNotBlank),
            keepaliveProbes = values["KEEPALIVE_PROBES"]?.takeIf(String::isNotBlank),
            persistentConfigExisted = values["EXISTS"].equals("true", true),
            persistentConfigBase64 = values["CONTENT"]?.takeIf(String::isNotBlank)
        )
    }
}
