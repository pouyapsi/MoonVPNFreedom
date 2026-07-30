package com.moonvpn.freedom.data.network

class OptimizationDecisionEngine {

    fun decide(
        comparison: OptimizationComparison
    ): OptimizationDecision {

        val beforeScore =
            comparison.before.score

        val afterScore =
            comparison.after.score

        if (
            beforeScore <= 0.0 ||
            afterScore <= 0.0
        ) {
            return OptimizationDecision.INCONCLUSIVE
        }

        val relativeChange =
            (afterScore - beforeScore) /
                beforeScore

        return when {
            relativeChange >= 0.05 ->
                OptimizationDecision.KEEP

            relativeChange <= -0.05 ->
                OptimizationDecision.ROLLBACK

            else ->
                OptimizationDecision.INCONCLUSIVE
        }
    }
}