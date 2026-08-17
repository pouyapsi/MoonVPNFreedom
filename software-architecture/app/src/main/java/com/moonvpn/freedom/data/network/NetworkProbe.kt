package com.moonvpn.freedom.data.network

import java.net.InetSocketAddress
import java.net.Socket
import kotlin.math.abs
import kotlin.math.sqrt

class NetworkProbe(
    private val connectTimeoutMs: Int = 3000,
    private val samples: Int = 5
) {

    fun probe(
        host: String,
        port: Int
    ): NetworkProbeResult {

        val timings = mutableListOf<Double>()

        repeat(samples) {

            try {

                val start =
                    System.nanoTime()

                Socket().use { socket ->

                    socket.connect(
                        InetSocketAddress(host, port),
                        connectTimeoutMs
                    )
                }

                val elapsed =
                    (System.nanoTime() - start) /
                        1_000_000.0

                timings += elapsed

            } catch (_: Exception) {
                // Failed samples are counted below.
            }
        }

        val successful =
            timings.size

        val lost =
            samples - successful

        val loss =
            if (samples == 0) {
                100.0
            } else {
                lost * 100.0 / samples
            }

        if (timings.isEmpty()) {

            return NetworkProbeResult(
                host = host,
                port = port,
                reachable = false,
                latencyMs = null,
                jitterMs = null,
                packetLossPercent = loss,
                samples = samples,
                error = "No successful connection samples."
            )
        }

        val average =
            timings.average()

        val variance =
            timings
                .map { value ->
                    val difference =
                        value - average

                    difference * difference
                }
                .average()

        val jitter =
            sqrt(variance)

        return NetworkProbeResult(
            host = host,
            port = port,
            reachable = true,
            latencyMs = average,
            jitterMs = jitter,
            packetLossPercent = loss,
            samples = samples
        )
    }
}