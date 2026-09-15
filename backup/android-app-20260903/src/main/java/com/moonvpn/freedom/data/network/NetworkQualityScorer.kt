package com.moonvpn.freedom.data.network

class NetworkQualityScorer {

    fun score(
        result: NetworkProbeResult
    ): NetworkQualityScore {

        if (!result.reachable) {
            return NetworkQualityScore(
                score = 0.0,
                latencyComponent = 0.0,
                jitterComponent = 0.0,
                packetLossComponent = 0.0
            )
        }

        val latency =
            result.latencyMs ?: 9999.0

        val jitter =
            result.jitterMs ?: 9999.0

        val loss =
            result.packetLossPercent ?: 100.0

        val latencyComponent =
            normalize(
                value = latency,
                ideal = 20.0,
                unacceptable = 500.0
            )

        val jitterComponent =
            normalize(
                value = jitter,
                ideal = 5.0,
                unacceptable = 200.0
            )

        val packetLossComponent =
            normalize(
                value = loss,
                ideal = 0.0,
                unacceptable = 20.0
            )

        val score =
            (
                latencyComponent * 0.45 +
                jitterComponent * 0.35 +
                packetLossComponent * 0.20
            )

        return NetworkQualityScore(
            score = score,
            latencyComponent = latencyComponent,
            jitterComponent = jitterComponent,
            packetLossComponent = packetLossComponent
        )
    }

    private fun normalize(
        value: Double,
        ideal: Double,
        unacceptable: Double
    ): Double {

        if (value <= ideal) {
            return 100.0
        }

        if (value >= unacceptable) {
            return 0.0
        }

        val range =
            unacceptable - ideal

        return (
            100.0 -
                ((value - ideal) / range * 100.0)
        ).coerceIn(0.0, 100.0)
    }
}