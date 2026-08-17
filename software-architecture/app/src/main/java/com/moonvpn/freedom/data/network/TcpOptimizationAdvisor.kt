package com.moonvpn.freedom.data.network

import com.moonvpn.freedom.data.server.ServerConnectionInfo

data class TcpOptimizationAssessment(
    val status: TcpOptimizationStatus,
    val recommendation: TcpOptimizationRecommendation
)

class TcpOptimizationAdvisor(
    private val inspector: TcpOptimizationInspector =
        TcpOptimizationInspector(),
    private val engine: TcpOptimizationRecommendationEngine =
        TcpOptimizationRecommendationEngine()
) {

    suspend fun assess(
        server: ServerConnectionInfo
    ): TcpOptimizationAssessment {

        val status =
            inspector.inspect(server)

        val recommendation =
            engine.recommend(status)

        return TcpOptimizationAssessment(
            status = status,
            recommendation = recommendation
        )
    }
}