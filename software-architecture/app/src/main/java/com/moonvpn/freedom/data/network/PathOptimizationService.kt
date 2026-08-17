package com.moonvpn.freedom.data.network

class PathOptimizationService(
    private val tester: NetworkQualityTester =
        NetworkQualityTester(),
    private val selector: PathSelector =
        PathSelector()
) {

    suspend fun evaluate(
        serverHost: String,
        serverPort: Int = 22,
        relayHost: String? = null,
        relayPort: Int = 22
    ): PathSelectionResult {

        val direct = tester.test(
            host = serverHost,
            port = serverPort
        )

        val relay = relayHost?.let {
            tester.test(
                host = it,
                port = relayPort
            )
        }

        return selector.select(
            direct = direct,
            relay = relay
        )
    }
}