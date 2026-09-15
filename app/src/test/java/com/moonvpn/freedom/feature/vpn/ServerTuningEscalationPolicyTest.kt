package com.moonvpn.freedom.feature.vpn

import com.moonvpn.freedom.data.network.BenchmarkSample
import com.moonvpn.freedom.data.network.NetworkBenchmarkResult
import com.moonvpn.freedom.data.network.NetworkBenchmark
import com.moonvpn.freedom.data.network.OptimizationDecision
import com.moonvpn.freedom.data.network.OptimizationWorkflowResult
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerTuningEscalationPolicyTest {
    @Test fun unstableBaselineEscalatesEvenAfterClientConfirmation() {
        assertTrue(ServerTuningEscalationPolicy.baselineContradictsClientStability(
            result(OptimizationDecision.INCONCLUSIVE)))
    }

    @Test fun measurementOnlyKeepDoesNotEscalate() {
        assertFalse(ServerTuningEscalationPolicy.baselineContradictsClientStability(
            result(OptimizationDecision.KEEP)))
    }

    @Test fun unavailableBaselineDoesNotTriggerRepeatedServerTrials() {
        val unavailable = OptimizationWorkflowResult(
            NetworkBenchmark().calculate(emptyList()), null, null, null,
            OptimizationDecision.INCONCLUSIVE, "VPN baseline unavailable"
        )
        assertFalse(ServerTuningEscalationPolicy.baselineContradictsClientStability(unavailable))
    }

    private fun result(decision: OptimizationDecision): OptimizationWorkflowResult {
        val sample = BenchmarkSample(100.0, 5.0, 0.0, 1_000.0, 500.0)
        val benchmark = NetworkBenchmarkResult(listOf(sample), 100.0, 5.0, 0.0,
            1_000.0, 500.0, 0.0)
        return OptimizationWorkflowResult(benchmark, null, null, null, decision, "test")
    }
}
