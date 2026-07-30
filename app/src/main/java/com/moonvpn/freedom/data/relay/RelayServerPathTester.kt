package com.moonvpn.freedom.data.relay

import com.moonvpn.freedom.data.server.RelayConnectionInfo
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.data.ssh.SshCommandService

class RelayServerPathTester(
    private val ssh: SshCommandService = SshCommandService()
) {

    suspend fun test(
        relay: RelayConnectionInfo,
        server: ServerConnectionInfo
    ): RelayServerPathResult {

        val command =
            "timeout 5 bash -c '</dev/tcp/${server.host}/${server.port}'"

        val start = System.nanoTime()

        val result = ssh.execute(
            server = com.moonvpn.freedom.data.server.ServerConnectionInfo(
                host = relay.host,
                port = relay.port,
                username = relay.username,
                password = relay.password
            ),
            command = command
        )

        val latency =
            (System.nanoTime() - start) / 1_000_000.0

        return RelayServerPathResult(
            reachable = result.success,
            latencyMs = if (result.success) latency else null,
            message = if (result.success) {
                "Relay can reach the target server."
            } else {
                result.stderr.ifBlank {
                    "Relay cannot reach the target server."
                }
            }
        )
    }
}