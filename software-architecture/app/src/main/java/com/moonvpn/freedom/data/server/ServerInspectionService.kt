package com.moonvpn.freedom.data.server

import com.moonvpn.freedom.data.ssh.SshCommandService

class ServerInspectionService(
    private val ssh: SshCommandService = SshCommandService()
) {

    suspend fun inspect(
        server: ServerConnectionInfo
    ): ServerInspectionResult {

        val os = ssh.execute(
            server,
            "uname -s"
        )

        val kernel = ssh.execute(
            server,
            "uname -r"
        )

        val architecture = ssh.execute(
            server,
            "uname -m"
        )

        val bbr = ssh.execute(
            server,
            "sysctl -n net.ipv4.tcp_congestion_control 2>/dev/null || true"
        )

        val bbrEnabled = bbr.stdout.trim() == "bbr"

        return ServerInspectionResult(
            reachable = os.success && kernel.success,
            os = os.stdout.trim().ifBlank { null },
            kernel = kernel.stdout.trim().ifBlank { null },
            architecture = architecture.stdout.trim().ifBlank { null },
            bbrEnabled = bbrEnabled,
            message = if (os.success && kernel.success) {
                "Server inspection completed."
            } else {
                "Unable to inspect server."
            }
        )
    }
}