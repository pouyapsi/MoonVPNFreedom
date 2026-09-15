package com.moonvpn.freedom.data.network

import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.data.ssh.SshCommandService

class NetworkInspector(
    private val ssh: SshCommandService = SshCommandService()
) {

    suspend fun inspect(
        server: ServerConnectionInfo
    ): NetworkInspectionResult {

        val current = ssh.execute(
            server,
            "sysctl -n net.ipv4.tcp_congestion_control 2>/dev/null || true"
        )

        val available = ssh.execute(
            server,
            "sysctl -n net.ipv4.tcp_allowed_congestion_control 2>/dev/null || true"
        )

        if (!current.success && !available.success) {
            return NetworkInspectionResult(
                success = false,
                message = "Unable to inspect TCP congestion control."
            )
        }

        val currentControl =
            current.stdout.trim().ifBlank { null }

        val controls =
            available.stdout
                .trim()
                .split(Regex("\\s+"))
                .filter { it.isNotBlank() }

        return NetworkInspectionResult(
            success = true,
            capabilities = NetworkCapabilities(
                tcpCongestionControl = currentControl,
                availableCongestionControls = controls,
                supportsBbr = "bbr" in controls ||
                        currentControl == "bbr",
                supportsBbrV2 = "bbr2" in controls
            ),
            message = "Network capabilities inspected."
        )
    }
}