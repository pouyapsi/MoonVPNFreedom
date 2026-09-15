package com.moonvpn.freedom.feature.vpn

enum class MuxPreference { PRESERVE, DISABLED, ENABLED }

data class VpnTuningProfile(
    val id: String,
    val title: String,
    val mtu: Int,
    val mux: MuxPreference,
    val muxConcurrency: Int = 0,
    val keepAliveIdleSeconds: Int? = null,
    val keepAliveIntervalSeconds: Int? = null
) {
    init {
        require(mtu in 1280..1500)
        require(muxConcurrency in 0..128)
    }

    companion object {
        fun original() = VpnTuningProfile("original-1280", "Original / MTU 1280", 1280,
            MuxPreference.PRESERVE)
    }
}
