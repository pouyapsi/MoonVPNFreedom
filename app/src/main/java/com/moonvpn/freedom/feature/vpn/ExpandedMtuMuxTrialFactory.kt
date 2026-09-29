package com.moonvpn.freedom.feature.vpn

import java.security.MessageDigest

/** Shared MTU/MUX matrix; panel policies decide where it is allowed to run. */
internal object ExpandedMtuMuxTrialFactory {
    fun create(
        candidate: XrayCandidate,
        idPrefix: String,
        titlePrefix: String,
        supportsMuxOverride: Boolean? = null
    ): List<XrayCandidate> {
        val supportsMux = supportsMuxOverride ?: runCatching {
            XrayTransportInspector.inspect(candidate).supportsClientMux
        }.getOrDefault(false)

        val profiles = buildList {
            add(VpnTuningProfile.original())
            MTU_VALUES.forEach { mtu ->
                add(VpnTuningProfile(
                    id = "$idPrefix-mtu-$mtu",
                    title = "$titlePrefix MTU $mtu / no MUX",
                    mtu = mtu,
                    mux = MuxPreference.DISABLED,
                    keepAliveIdleSeconds = 30,
                    keepAliveIntervalSeconds = 15
                ))
            }
            if (supportsMux) {
                MUX_VALUES.forEach { concurrency ->
                    add(VpnTuningProfile(
                        id = "$idPrefix-mux-$concurrency",
                        title = "$titlePrefix MTU 1360 / MUX $concurrency",
                        mtu = 1360,
                        mux = MuxPreference.ENABLED,
                        muxConcurrency = concurrency,
                        keepAliveIdleSeconds = 30,
                        keepAliveIntervalSeconds = 15
                    ))
                }
            }
        }

        return profiles.map { profile ->
            candidate.copy(id = hash("${candidate.id}:${profile.id}"), tuning = profile)
        }
    }

    val mtuValues: Set<Int> get() = MTU_VALUES.toSet()
    val muxValues: Set<Int> get() = MUX_VALUES.toSet()

    private fun hash(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray())
        .take(12)
        .joinToString("") { "%02x".format(it) }

    private val MTU_VALUES = intArrayOf(1280, 1320, 1360, 1400, 1420, 1460)
    private val MUX_VALUES = intArrayOf(2, 4, 8)
}
