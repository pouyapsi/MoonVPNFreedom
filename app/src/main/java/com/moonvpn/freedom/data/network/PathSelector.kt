package com.moonvpn.freedom.data.network

class PathSelector {

    fun select(
        direct: NetworkQualityTestResult,
        relay: NetworkQualityTestResult?
    ): PathSelectionResult {

        val directScore =
            PathScoringPolicy.score(direct)

        val relayScore =
            relay?.let {
                PathScoringPolicy.score(it)
            }

        if (relay == null || relayScore == null) {
            return PathSelectionResult(
                selectedPath = ConnectionPath.DIRECT,
                direct = direct,
                relay = null,
                reason = "No relay is available."
            )
        }

        if (directScore >= relayScore) {
            return PathSelectionResult(
                selectedPath = ConnectionPath.DIRECT,
                direct = direct,
                relay = relay,
                reason = "Direct path has the better measured score."
            )
        }

        return PathSelectionResult(
            selectedPath = ConnectionPath.RELAY,
            direct = direct,
            relay = relay,
            reason = "Relay path has the better measured score."
        )
    }
}
