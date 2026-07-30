package com.moonvpn.freedom.data.network

import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.data.ssh.SshCommandService

class TcpTuningInspector(
    private val ssh: SshCommandService = SshCommandService()
) {

    suspend fun inspect(
        server: ServerConnectionInfo
    ): TcpTuningStatus {

        val congestion = ssh.execute(
            server,
            "sysctl -n net.ipv4.tcp_congestion_control 2>/dev/null || true"
        )

        val available = ssh.execute(
            server,
            "sysctl -n net.ipv4.tcp_allowed_congestion_control 2>/dev/null || true"
        )

        val qdisc = ssh.execute(
            server,
            "sysctl -n net.core.default_qdisc 2>/dev/null || true"
        )

        val algorithms = available.stdout
            .trim()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }

        val recommended =
            if ("bbr" in algorithms) "bbr" else null

        val recommendedQdisc =
            if (recommended == "bbr") "fq" else null

        return TcpTuningStatus(
            congestionControl =
                congestion.stdout.trim().ifBlank { null },

            availableAlgorithms = algorithms,

            defaultQdisc =
                qdisc.stdout.trim().ifBlank { null },

            recommendedCongestionControl =
                recommended,

            recommendedQdisc =
                recommendedQdisc
        )
    }
}