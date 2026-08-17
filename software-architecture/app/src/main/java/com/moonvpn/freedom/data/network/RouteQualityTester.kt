package com.moonvpn.freedom.data.network

class RouteQualityTester(
    private val tester: NetworkQualityTester =
        NetworkQualityTester()
) {

    fun testDirect(
        server: NetworkEndpoint
    ): RouteQualityResult {

        val result =
            tester.test(
                host = server.host,
                port = server.port
            )

        return RouteQualityResult(
            route = NetworkRoute.DIRECT,
            reachable = result.probe.reachable,
            directToServer = result,
            totalLatencyMs = result.averageLatencyMs,
            totalJitterMs = result.jitterMs,
            totalPacketLossPercent =
                result.packetLossPercent,
            score = result.score.score
        )
    }

    fun testRelay(
        relay: NetworkEndpoint,
        server: NetworkEndpoint
    ): RouteQualityResult {

        val clientToRelay =
            tester.test(
                host = relay.host,
                port = relay.port
            )

        /*
         * This is currently a placeholder for the second hop.
         * The Android client cannot legitimately measure
         * Relay -> Server by connecting to the server as if
         * the relay were the source.
         *
         * The real second-hop measurement will be performed
         * by an SSH/server-side probe in the next layer.
         */
        return RouteQualityResult(
            route = NetworkRoute.RELAY,
            reachable = clientToRelay.probe.reachable,
            clientToRelay = clientToRelay,
            totalLatencyMs =
                clientToRelay.averageLatencyMs,
            totalJitterMs =
                clientToRelay.jitterMs,
            totalPacketLossPercent =
                clientToRelay.packetLossPercent,
            score = clientToRelay.score.score
        )
    }
}