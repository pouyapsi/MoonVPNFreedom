package com.moonvpn.freedom.data.network

import com.moonvpn.freedom.data.server.ServerConnectionInfo

class TcpOptimizationInspector(
    private val executor: SshCommandExecutor =
        SshCommandExecutor(),
    private val systemInfoReader: RemoteSystemInfoReader =
        RemoteSystemInfoReader()
) {

    suspend fun inspect(
        server: ServerConnectionInfo
    ): TcpOptimizationStatus {

        val system =
            systemInfoReader.read(server)

        val output =
            executor.execute(
                server = server,
                command = """
                    printf 'BBR_AVAILABLE='
                    if sysctl net.ipv4.tcp_available_congestion_control 2>/dev/null | grep -qw bbr; then
                        printf 'true'
                    else
                        printf 'false'
                    fi
                    printf '\n'

                    printf 'FQ_AVAILABLE='
                    if tc qdisc add dev lo root fq 2>/dev/null; then
                        tc qdisc del dev lo root 2>/dev/null || true
                        printf 'true'
                    else
                        tc qdisc del dev lo root 2>/dev/null || true
                        printf 'false'
                    fi
                    printf '\n'
                """.trimIndent()
            )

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

        val currentQdisc =
            system.qdisc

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