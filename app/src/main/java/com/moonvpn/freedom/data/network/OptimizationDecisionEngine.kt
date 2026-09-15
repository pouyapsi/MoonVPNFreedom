package com.moonvpn.freedom.data.network

class OptimizationDecisionEngine {

    fun decide(
        comparison: OptimizationComparison
    ): OptimizationDecision {
        return MeasuredGainPolicy.decide(comparison.before, comparison.after)
    }
}
