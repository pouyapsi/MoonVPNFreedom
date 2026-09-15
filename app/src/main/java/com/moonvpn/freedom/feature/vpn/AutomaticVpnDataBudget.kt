package com.moonvpn.freedom.feature.vpn

import com.moonvpn.freedom.data.network.VpnTransferBudget

/** Payload accounting excludes small TLS, trace, latency and protocol headers. */
object AutomaticVpnDataBudget {
    fun maximumPayloadBytes(withRelay: Boolean): Long {
        // Reserve one fresh-connection retry for every mobile transfer probe.
        val methods = 2L * 4L * VpnBenchmarkPlan.SCREEN.payloadBytes
        val profiles = 2L * 5L * VpnBenchmarkPlan.SCREEN.payloadBytes
        val confirmationWithFallback = 2L * 2L * VpnBenchmarkPlan.CONFIRM.payloadBytes
        val serverLegs = if (withRelay) 2L else 1L
        // Baseline + candidate + possible confirmation, each with five samples.
        val bbrBeforeAfter = serverLegs * 3L * 5L *
            (VpnTransferBudget.LOW_DATA.downloadBytes + VpnTransferBudget.LOW_DATA.uploadBytes)
        return methods + profiles + confirmationWithFallback + bbrBeforeAfter
    }

    private val VpnBenchmarkPlan.payloadBytes: Long
        get() = rounds.toLong() * (downloadBytes + uploadBytes)
}
