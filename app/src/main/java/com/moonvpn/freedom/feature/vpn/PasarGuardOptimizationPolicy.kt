package com.moonvpn.freedom.feature.vpn

import com.moonvpn.freedom.data.model.ServerInfo
import java.security.MessageDigest

/** Client-side trial policy kept separate from the generic and 3x-ui paths. */
object PasarGuardOptimizationPolicy {
    fun appliesTo(server: ServerInfo?): Boolean = server?.panelName
        ?.trim()
        ?.replace("-", "")
        ?.replace("_", "")
        ?.replace(" ", "")
        ?.equals("pasarguard", ignoreCase = true) == true

    fun tuningVariants(
        candidate: XrayCandidate,
        supportsMuxOverride: Boolean? = null
    ): List<XrayCandidate> {
        val supportsMux = supportsMuxOverride ?: runCatching {
            XrayTransportInspector.inspect(candidate).supportsClientMux
        }.getOrDefault(false)

        val profiles = buildList {
            add(VpnTuningProfile.original())
            add(noMux("pg-stable-1280", "PasarGuard stable MTU 1280 / no MUX", 1280, 20, 10))
            add(noMux("pg-mobile-1320", "PasarGuard mobile MTU 1320 / no MUX", 1320, 25, 10))
            add(noMux("pg-balanced-1360", "PasarGuard balanced MTU 1360 / no MUX", 1360, 30, 15))
            add(noMux("pg-capacity-1400", "PasarGuard capacity MTU 1400 / no MUX", 1400, 40, 15))
            add(noMux("pg-capacity-1420", "PasarGuard capacity MTU 1420 / no MUX", 1420, 45, 15))
            add(noMux("pg-wide-1460", "PasarGuard wide-path MTU 1460 / no MUX", 1460, 45, 15))
            if (supportsMux) {
                add(mux("pg-mux2-1280", "PasarGuard MTU 1280 / MUX 2", 1280, 2))
                add(mux("pg-mux2-1320", "PasarGuard MTU 1320 / MUX 2", 1320, 2))
                add(mux("pg-mux4-1360", "PasarGuard MTU 1360 / MUX 4", 1360, 4))
                add(mux("pg-mux8-1400", "PasarGuard MTU 1400 / MUX 8", 1400, 8))
            }
        }

        return profiles.map { profile ->
            candidate.copy(id = hash("${candidate.id}:${profile.id}"), tuning = profile)
        }
    }

    private fun noMux(
        id: String,
        title: String,
        mtu: Int,
        keepAliveIdle: Int,
        keepAliveInterval: Int
    ) = VpnTuningProfile(
        id = id,
        title = title,
        mtu = mtu,
        mux = MuxPreference.DISABLED,
        keepAliveIdleSeconds = keepAliveIdle,
        keepAliveIntervalSeconds = keepAliveInterval
    )

    private fun mux(id: String, title: String, mtu: Int, concurrency: Int) = VpnTuningProfile(
        id = id,
        title = title,
        mtu = mtu,
        mux = MuxPreference.ENABLED,
        muxConcurrency = concurrency,
        keepAliveIdleSeconds = 25,
        keepAliveIntervalSeconds = 10
    )

    private fun hash(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray())
        .take(12)
        .joinToString("") { "%02x".format(it) }
}
