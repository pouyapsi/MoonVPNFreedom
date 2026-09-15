package com.moonvpn.freedom.feature.vpn

import com.moonvpn.freedom.data.network.BenchmarkSample
import com.moonvpn.freedom.data.network.NetworkBenchmarkResult
import org.junit.Assert.assertEquals
import org.junit.Test

class AutomaticConfigRankerTest {
    @Test fun stableLowDelayCandidateCanBeatRawDownloadOnlyCandidate() {
        val fastButUnstable = result("fast", down = 20_000.0, latency = 180.0, jitter = 90.0)
        val stable = result("stable", down = 16_000.0, latency = 70.0, jitter = 8.0)
        assertEquals("stable", AutomaticConfigRanker.rank(listOf(fastButUnstable, stable)).first().candidate.id)
    }

    @Test fun failedCandidateIsNeverSelectedAheadOfMeasuredCandidate() {
        val candidate = XrayCandidate("failed", "failed", "{}", "proxy")
        val failed = AutomaticConfigResult(candidate, LatencyEvidence(candidate, 0, null, null), null, "failed")
        assertEquals("stable", AutomaticConfigRanker.rank(listOf(failed,
            result("stable", 1000.0, 100.0, 10.0))).first().candidate.id)
    }

    @Test fun stabilityIsARequirementEvenWhenUnstablePathHasMoreRawSpeed() {
        val unstable = result("unstable", down = 100_000.0, latency = 50.0, jitter = 20.0)
        val stable = result("stable", down = 2_000.0, latency = 150.0, jitter = 10.0)
        assertEquals("stable", AutomaticConfigRanker.rank(listOf(unstable, stable)).first().candidate.id)
    }

    private fun result(id: String, down: Double, latency: Double, jitter: Double): AutomaticConfigResult {
        val candidate = XrayCandidate(id, id, "{}", "proxy")
        val sample = BenchmarkSample(latency, jitter, 0.0, down, down / 2)
        val benchmark = NetworkBenchmarkResult(listOf(sample), latency, jitter, 0.0, down, down / 2, 0.0)
        return AutomaticConfigResult(candidate, LatencyEvidence(candidate, 3, latency, jitter), benchmark)
    }
}
