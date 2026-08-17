package com.moonvpn.freedom.data.network

class NetworkQualityTester(
    private val probe: NetworkProbe = NetworkProbe(),
    private val scorer: NetworkQualityScorer = NetworkQualityScorer()
) {

    fun test(
        host: String,
        port: Int
    ): NetworkQualityTestResult {

        val probeResult =
            probe.probe(host, port)

        val score =
            scorer.score(probeResult)

        return NetworkQualityTestResult(
            probe = probeResult,
            score = score
        )
    }
}