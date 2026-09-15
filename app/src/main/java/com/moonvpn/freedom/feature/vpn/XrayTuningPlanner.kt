package com.moonvpn.freedom.feature.vpn

import com.moonvpn.freedom.data.model.ServerInfo
import java.security.MessageDigest

object XrayTuningPlanner {
    fun methodFinalists(
        evidence: List<LatencyEvidence>,
        server: ServerInfo,
        limit: Int = 4
    ): List<LatencyEvidence> {
        // Native ping is only a cheap ordering hint. Some mobile networks block
        // connectivity-check hosts while the same outbound works through TUN,
        // so the real VPN benchmark—not ping—decides whether a candidate works.
        val qualified = evidence
        val routeOf: (LatencyEvidence) -> VpnRouteKind = {
            XrayTransportInspector.route(it.candidate, server, it.observedExitIp)
        }
        val nonRelay = qualified.filter { routeOf(it) != VpnRouteKind.RELAY }
        val relay = qualified.filter { routeOf(it) == VpnRouteKind.RELAY }
        val nonRelayLimit = if (nonRelay.isNotEmpty() && relay.isNotEmpty()) limit - 1 else limit
        val diverse = nonRelay.distinctBy {
            runCatching { XrayTransportInspector.inspect(it.candidate).signature }
                .getOrDefault(it.candidate.id)
        }.take(nonRelayLimit).toMutableList()
        if (diverse.size < limit) relay.firstOrNull()?.let(diverse::add)
        qualified.filterNot { candidate -> diverse.any { it.candidate.id == candidate.candidate.id } }
            .take(limit - diverse.size).forEach(diverse::add)
        return diverse
    }

    fun tuningVariants(
        candidate: XrayCandidate,
        supportsMuxOverride: Boolean? = null
    ): List<XrayCandidate> {
        val supportsMux = supportsMuxOverride ?: runCatching {
            XrayTransportInspector.inspect(candidate).supportsClientMux
        }.getOrDefault(false)
        val profiles = buildList {
            add(VpnTuningProfile.original())
            add(VpnTuningProfile("stable-1280", "Stable MTU 1280 / no MUX", 1280,
                MuxPreference.DISABLED, keepAliveIdleSeconds = 30, keepAliveIntervalSeconds = 15))
            add(VpnTuningProfile("balanced-1360", "Balanced MTU 1360 / no MUX", 1360,
                MuxPreference.DISABLED, keepAliveIdleSeconds = 30, keepAliveIntervalSeconds = 15))
            add(VpnTuningProfile("capacity-1420", "Capacity MTU 1420 / no MUX", 1420,
                MuxPreference.DISABLED, keepAliveIdleSeconds = 45, keepAliveIntervalSeconds = 15))
            if (supportsMux) add(VpnTuningProfile("interactive-mux4-1360",
                "Interactive MTU 1360 / MUX 4", 1360, MuxPreference.ENABLED, 4,
                keepAliveIdleSeconds = 30, keepAliveIntervalSeconds = 15))
        }
        return profiles.map { profile ->
            candidate.copy(id = hash("${candidate.id}:${profile.id}"), tuning = profile)
        }
    }

    fun preferDirect(
        ranked: List<AutomaticConfigResult>,
        server: ServerInfo,
        tolerancePoints: Double = 12.0,
        routeOf: (AutomaticConfigResult) -> VpnRouteKind = {
            XrayTransportInspector.route(it.candidate, server, it.observedExitIp)
        }
    ): AutomaticConfigResult? {
        val measured = ranked.filter { it.benchmark != null && it.score != null }
        val best = measured.firstOrNull() ?: return null
        if (routeOf(best) != VpnRouteKind.RELAY) return best
        val direct = measured.firstOrNull {
            routeOf(it) == VpnRouteKind.DIRECT
        }
        return if (direct != null && direct.score!! >= best.score!! - tolerancePoints) direct else best
    }

    private fun hash(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray()).take(12).joinToString("") { "%02x".format(it) }
}
