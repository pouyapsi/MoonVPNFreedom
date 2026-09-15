package com.moonvpn.freedom.feature.vpn

import com.moonvpn.freedom.data.network.NetworkBenchmarkResult
import kotlin.math.max

internal object VpnPathStabilityPolicy {
    fun isStable(result: NetworkBenchmarkResult?): Boolean {
        result ?: return false
        val latency = result.averageLatencyMs ?: return false
        val jitter = result.averageJitterMs ?: return false
        val loss = result.averagePacketLossPercent ?: return false
        if (!latency.isFinite() || !jitter.isFinite() || !loss.isFinite() || latency <= 0.0) {
            return false
        }
        // Allow a small fixed margin on low-latency links and 25% of RTT otherwise.
        return jitter <= max(15.0, latency * 0.25) && loss <= 2.0
    }
}
