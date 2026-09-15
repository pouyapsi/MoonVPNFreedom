package com.moonvpn.freedom.feature.vpn

import com.moonvpn.freedom.data.network.OptimizationDecision
import com.moonvpn.freedom.data.network.OptimizationWorkflowResult

internal object ServerTuningEscalationPolicy {
    fun baselineContradictsClientStability(result: OptimizationWorkflowResult): Boolean =
        result.tuning == null && result.decision == OptimizationDecision.INCONCLUSIVE &&
            result.beforeBenchmark.samples.isNotEmpty()
}
