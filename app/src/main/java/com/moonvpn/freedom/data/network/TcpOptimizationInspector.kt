package com.moonvpn.freedom.data.network

import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.data.ssh.SshConnectionPurpose

class TcpOptimizationInspector(
    private val executor: SshCommandExecutor =
        SshCommandExecutor(SshConnectionPurpose.VPN_OPTIMIZATION),
    private val systemInfoReader: RemoteSystemInfoReader =
        RemoteSystemInfoReader()
) {

    suspend fun inspect(
        server: ServerConnectionInfo
    ): TcpOptimizationStatus {

        val system =
            systemInfoReader.read(server)

        val result =
            executor.executeDetailedAsRoot(
                server = server,
                command = """
                    set -e
                    printf 'BBR_AVAILABLE='
                    if sysctl -n net.ipv4.tcp_available_congestion_control 2>/dev/null | grep -qw bbr || modprobe -n tcp_bbr >/dev/null 2>&1; then
                        printf 'true'
                    else
                        printf 'false'
                    fi
                    printf '\n'

                    printf 'FQ_AVAILABLE='
                    if command -v tc >/dev/null 2>&1 && (modprobe -n sch_fq >/dev/null 2>&1 || grep -qw sch_fq /proc/modules); then
                        printf 'true'
                    else
                        printf 'false'
                    fi
                    printf '\n'
                """.trimIndent()
            )

        if (!result.success) {
            throw IllegalStateException(
                result.error ?: result.stderr.ifBlank { "Could not inspect TCP capabilities." }
            )
        }

        val output = result.stdout

        val values =
            output.lines()
                .mapNotNull { line ->
                    val index = line.indexOf('=')

                    if (index <= 0) {
                        null
                    } else {
                        line.substring(0, index).trim() to
                            line.substring(index + 1).trim()
                    }
                }
                .toMap()

        val bbrAvailable =
            values["BBR_AVAILABLE"]
                ?.equals("true", true)
                ?: false

        val fqAvailable =
            values["FQ_AVAILABLE"]
                ?.equals("true", true)
                ?: false

        val currentCc =
            system.congestionControl

        val activeQueue = executor.executeDetailedAsRoot(server, ActiveQdiscCommands.command("inspect"))
        val currentQdisc = activeQueue.stdout.trim().takeIf { activeQueue.success && it.isNotBlank() }

        return TcpOptimizationStatus(
            bbrAvailable = bbrAvailable,
            bbrEnabled =
                currentCc.equals("bbr", true),
            fqAvailable = fqAvailable,
            fqEnabled =
                currentQdisc.equals("fq", true),
            currentCongestionControl =
                currentCc,
            currentQdisc =
                currentQdisc,
            kernel = system.kernel,
            architecture = system.architecture
        )
    }
}
