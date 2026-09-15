package com.moonvpn.freedom.data.network

class TcpOptimizationRecommendationEngine {

    fun recommend(
        status: TcpOptimizationStatus
    ): TcpOptimizationRecommendation {

        if (
            status.bbrEnabled &&
            status.fqEnabled
        ) {
            return TcpOptimizationRecommendation(
                type =
                    TcpOptimizationRecommendationType.NO_CHANGE,
                reason =
                    "BBR and FQ are already active.",
                safeToApplyAutomatically = false
            )
        }

        if (
            status.bbrAvailable &&
            status.fqAvailable &&
            !status.bbrEnabled &&
            !status.fqEnabled
        ) {
            return TcpOptimizationRecommendation(
                type =
                    TcpOptimizationRecommendationType.ENABLE_BBR_AND_FQ,
                reason =
                    "BBR is available but not active and FQ is not active.",
                safeToApplyAutomatically = true
            )
        }

        if (
            status.bbrAvailable &&
            !status.bbrEnabled
        ) {
            return TcpOptimizationRecommendation(
                type =
                    TcpOptimizationRecommendationType.ENABLE_BBR,
                reason =
                    "BBR is available but is not currently enabled.",
                safeToApplyAutomatically = true
            )
        }

        if (
            status.fqAvailable &&
            !status.fqEnabled
        ) {
            return TcpOptimizationRecommendation(
                type =
                    TcpOptimizationRecommendationType.SET_FQ_QDISC,
                reason =
                    "FQ is available but is not currently active.",
                safeToApplyAutomatically = true
            )
        }

        return TcpOptimizationRecommendation(
            type =
                TcpOptimizationRecommendationType.MANUAL_REVIEW,
            reason =
                "The required TCP optimization is not available or could not be verified.",
            safeToApplyAutomatically = false
        )
    }
}