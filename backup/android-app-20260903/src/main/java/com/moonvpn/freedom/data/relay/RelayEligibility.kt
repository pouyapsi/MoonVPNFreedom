package com.moonvpn.freedom.data.relay

data class RelayEligibility(
    val eligible: Boolean,
    val reason: String
) {

    companion object {

        fun from(
            report: RelayPathReport
        ): RelayEligibility {

            if (!report.clientToRelay.reachable) {
                return RelayEligibility(
                    eligible = false,
                    reason = "Client cannot reach relay."
                )
            }

            if (!report.relayToServer.reachable) {
                return RelayEligibility(
                    eligible = false,
                    reason = "Relay cannot reach server."
                )
            }

            return RelayEligibility(
                eligible = true,
                reason = "Relay path is usable."
            )
        }
    }
}