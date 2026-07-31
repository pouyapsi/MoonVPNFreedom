package com.moonvpn.freedom.data.network

object PathScoringPolicy {

    fun score(
        result: NetworkQualityTestResult
    ): Double {

        if (!result.reachable) {
            return Double.POSITIVE_INFINITY
        }

        val latency = result.averageLatencyMs ?: 10_000.0
        val jitter = result.jitterMs ?: 10_000.0
        val loss = result.packetLossPercent ?: 100.0

        // Lower is better.
        return latency +
                (jitter * 2.0) +
                (loss * 10.0)
    }
}
