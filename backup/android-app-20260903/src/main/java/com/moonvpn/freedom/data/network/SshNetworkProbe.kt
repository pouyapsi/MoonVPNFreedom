package com.moonvpn.freedom.data.network

import com.moonvpn.freedom.data.server.ServerConnectionInfo

class SshNetworkProbe(
    private val sshExecutor: SshCommandExecutor =
        SshCommandExecutor(),
    private val parser: SshProbeOutputParser =
        SshProbeOutputParser()
) {

    suspend fun probe(
        sourceServer: ServerConnectionInfo,
        destinationHost: String,
        destinationPort: Int
    ): NetworkProbeResult {

        val command =
            SshProbeCommand.ping(
                host = destinationHost
            )

        val output =
            sshExecutor.execute(
                server = sourceServer,
                command = command
            )

        return parser.parse(
            host = destinationHost,
            port = destinationPort,
            output = output
        )
    }
}