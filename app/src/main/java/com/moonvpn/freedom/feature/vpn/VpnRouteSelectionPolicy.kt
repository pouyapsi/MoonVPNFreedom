package com.moonvpn.freedom.feature.vpn

import com.moonvpn.freedom.data.model.ServerInfo

/** Selects Relay only when its real VPN measurements justify the extra hop. */
internal object VpnRouteSelectionPolicy {
    fun select(
        ranked: List<AutomaticConfigResult>,
        server: ServerInfo,
        tolerancePoints: Double,
        routeOf: (AutomaticConfigResult) -> VpnRouteKind
    ): AutomaticConfigResult? {
        val measured = ranked.filter { it.benchmark != null && it.score != null }
        val best = measured.firstOrNull() ?: return null
        if (!server.hasRelay || server.relayIp.isBlank()) return best

        val direct = measured.firstOrNull { routeOf(it) == VpnRouteKind.DIRECT }
            ?: return best
        val relay = measured.firstOrNull { routeOf(it) == VpnRouteKind.RELAY }
            ?: return direct
        if (best !== relay) return best

        val directStable = VpnPathStabilityPolicy.isStable(direct.benchmark)
        val relayStable = VpnPathStabilityPolicy.isStable(relay.benchmark)
        if (directStable && !relayStable) return direct
        if (relayStable && !directStable) return relay

        if (hasUsefulSpeedGain(direct, relay) && relayHealthIsComparable(direct, relay)) {
            return relay
        }
        return if (direct.score!! >= relay.score!! - tolerancePoints) direct else relay
    }

    private fun hasUsefulSpeedGain(
        direct: AutomaticConfigResult,
        relay: AutomaticConfigResult
    ): Boolean {
        val directDown = direct.benchmark?.averageDownloadKbps ?: return false
        val relayDown = relay.benchmark?.averageDownloadKbps ?: return false
        if (directDown <= 0.0 || relayDown <= 0.0) return false
        val requiredRatio = if (directDown < LOW_SPEED_KBPS) 1.10 else 1.20
        return relayDown >= directDown * requiredRatio
    }

    private fun relayHealthIsComparable(
        direct: AutomaticConfigResult,
        relay: AutomaticConfigResult
    ): Boolean {
        val directBenchmark = direct.benchmark ?: return false
        val relayBenchmark = relay.benchmark ?: return false
        val directLoss = directBenchmark.averagePacketLossPercent ?: 100.0
        val relayLoss = relayBenchmark.averagePacketLossPercent ?: 100.0
        if (relayLoss > directLoss + MAX_ADDED_LOSS_PERCENT) return false

        val directLatency = directBenchmark.averageLatencyMs ?: return false
        val relayLatency = relayBenchmark.averageLatencyMs ?: return false
        return relayLatency <= directLatency + MAX_ADDED_LATENCY_MS
    }

    private const val LOW_SPEED_KBPS = 4_000.0
    private const val MAX_ADDED_LATENCY_MS = 120.0
    private const val MAX_ADDED_LOSS_PERCENT = 0.5
}
