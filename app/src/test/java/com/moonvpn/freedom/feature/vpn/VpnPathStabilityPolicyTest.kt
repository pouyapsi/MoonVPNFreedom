package com.moonvpn.freedom.feature.vpn

import com.moonvpn.freedom.data.network.BenchmarkSample
import com.moonvpn.freedom.data.network.NetworkBenchmarkResult
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VpnPathStabilityPolicyTest {
    @Test fun acceptsLowJitterAndLowLoss() {
        assertTrue(VpnPathStabilityPolicy.isStable(result(235.8, 7.4, 0.0)))
    }

    @Test fun rejectsJitterThatIsLargeRelativeToLatency() {
        assertFalse(VpnPathStabilityPolicy.isStable(result(292.8, 101.2, 0.0)))
    }

    @Test fun rejectsMaterialPacketLoss() {
        assertFalse(VpnPathStabilityPolicy.isStable(result(120.0, 8.0, 2.1)))
    }

    private fun result(latency: Double, jitter: Double, loss: Double): NetworkBenchmarkResult {
        val sample = BenchmarkSample(latency, jitter, loss, 2_000.0, 1_000.0)
        return NetworkBenchmarkResult(listOf(sample), latency, jitter, loss,
            sample.downloadKbps, sample.uploadKbps, 0.0)
    }
}
