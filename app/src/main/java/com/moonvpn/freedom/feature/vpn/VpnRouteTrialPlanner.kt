package com.moonvpn.freedom.feature.vpn

import com.moonvpn.freedom.data.model.ServerInfo

/** Keeps both direct and Relay paths inside the bounded real-VPN screening budget. */
internal object VpnRouteTrialPlanner {
    fun coverAvailableRoutes(
        candidates: List<LatencyEvidence>,
        server: ServerInfo,
        trialLimit: Int
    ): List<LatencyEvidence> {
        if (trialLimit <= 0 || candidates.isEmpty()) return emptyList()

        val selected = mutableListOf<LatencyEvidence>()
        fun addFirst(kind: VpnRouteKind) {
            candidates.firstOrNull { evidence ->
                routeOf(evidence, server) == kind && selected.none {
                    it.candidate.id == evidence.candidate.id
                }
            }?.let(selected::add)
        }

        selected += candidates.first()
        if (server.hasRelay && server.relayIp.isNotBlank()) {
            val firstRoute = routeOf(candidates.first(), server)
            if (firstRoute == VpnRouteKind.RELAY) addFirst(VpnRouteKind.DIRECT)
            else addFirst(VpnRouteKind.RELAY)
        }
        candidates.forEach { evidence ->
            if (selected.size < trialLimit && selected.none {
                    it.candidate.id == evidence.candidate.id
                }) {
                selected += evidence
            }
        }
        return selected.take(trialLimit)
    }

    private fun routeOf(evidence: LatencyEvidence, server: ServerInfo): VpnRouteKind =
        XrayTransportInspector.route(
            evidence.candidate,
            server,
            evidence.observedExitIp
        )
}
