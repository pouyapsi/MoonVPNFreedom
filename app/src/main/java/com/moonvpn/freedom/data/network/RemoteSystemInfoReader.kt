package com.moonvpn.freedom.data.network

import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.data.ssh.SshConnectionPurpose

class RemoteSystemInfoReader(
    private val executor: SshCommandExecutor =
        SshCommandExecutor(SshConnectionPurpose.VPN_OPTIMIZATION)
) {

    suspend fun read(
        server: ServerConnectionInfo
    ): RemoteSystemInfo {

        val command = """
            printf '%s\n' "$(uname -r)"
            printf '%s\n' "$(uname -m)"
            printf '%s\n' "$(uname -s)"
            printf '%s\n' "$(sysctl -n net.ipv4.tcp_congestion_control 2>/dev/null || true)"
            printf '%s\n' "$(sysctl -n net.core.default_qdisc 2>/dev/null || true)"
        """.trimIndent()

        val output =
            executor.execute(
                server = server,
                command = command
            )

        val lines =
            output.lines()
                .map { it.trim() }
                .filter { it.isNotEmpty() }

        return RemoteSystemInfo(
            kernel =
                lines.getOrNull(0)
                    ?: "unknown",

            architecture =
                lines.getOrNull(1)
                    ?: "unknown",

            operatingSystem =
                lines.getOrNull(2)
                    ?: "unknown",

            congestionControl =
                lines.getOrNull(3)
                    ?.takeIf { it.isNotBlank() },

            qdisc =
                lines.getOrNull(4)
                    ?.takeIf { it.isNotBlank() }
        )
    }
}
