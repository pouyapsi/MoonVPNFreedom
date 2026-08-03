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
            persistentConfigExisted = values["EXISTS"].equals("true", true),
            persistentConfigBase64 = values["CONTENT"]?.takeIf(String::isNotBlank)
        )
    }
}
