package com.moonvpn.freedom.feature.vpn

data class VpnBenchmarkPlan(
    val rounds: Int,
    val latencyAttemptsPerRound: Int,
    val downloadBytes: Int,
    val uploadBytes: Int
) {
    companion object {
        val SCREEN = VpnBenchmarkPlan(1, 4, 192 * 1024, 64 * 1024)
        // Several independent modest transfers survive lossy mobile paths better than one
        // large request while still providing repeated confirmation evidence.
        val CONFIRM = VpnBenchmarkPlan(3, 5, 192 * 1024, 64 * 1024)
    }
}
