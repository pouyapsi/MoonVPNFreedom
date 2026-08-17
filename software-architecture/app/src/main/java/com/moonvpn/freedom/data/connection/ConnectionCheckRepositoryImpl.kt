package com.moonvpn.freedom.data.connection

import com.moonvpn.freedom.data.server.ConnectionTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

class ConnectionCheckRepositoryImpl :
    ConnectionCheckRepository {

    override suspend fun check(
        target: ConnectionTarget
    ): ConnectionCheckResult {

        return withContext(Dispatchers.IO) {

            val host: String
            val port: Int

            when (target) {
                is ConnectionTarget.Direct -> {
                    host = target.server.host
                    port = target.server.port
                }

                is ConnectionTarget.ThroughRelay -> {
                    host = target.relay.host
                    port = target.relay.port
                }
            }

            val start = System.currentTimeMillis()

            try {
                Socket().use { socket ->
                    socket.connect(
                        InetSocketAddress(host, port),
                        5_000
                    )
                }

                val latency =
                    System.currentTimeMillis() - start

                ConnectionCheckResult(
                    reachable = true,
                    latencyMs = latency,
                    message = "Connection successful."
                )

            } catch (e: Exception) {

                ConnectionCheckResult(
                    reachable = false,
                    message = e.message ?: "Connection failed."
                )
            }
        }
    }
}