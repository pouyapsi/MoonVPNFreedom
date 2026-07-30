package com.moonvpn.freedom.data.network

object PathScoringPolicy {

    fun score(
        result: NetworkQualityResult
    ): Double {

        if (!result.reachable) {
            return Double.POSITIVE_INFINITY
        }

        val latency = result.averageLatencyMs ?: 10_000.0
        val jitter = result.jitterMs ?: 10_000.0
        val loss = result.packetLossPercent

        // Lower is better.
        return latency +
                (jitter * 2.0) +
                (loss * 10.0)
    }
}