package com.moonvpn.freedom.data.network

import com.moonvpn.freedom.data.optimization.OptimizationAction
import com.moonvpn.freedom.data.optimization.OptimizationActionStore
import com.moonvpn.freedom.data.server.ServerConnectionInfo

class TcpOptimizationAdvisorService(
    private val inspector: TcpTuningInspector =
        TcpTuningInspector(),
    private val advisor: TcpTuningAdvisor =
        TcpTuningAdvisor()
) {

    suspend fun analyze(
        server: ServerConnectionInfo
    ): List<OptimizationAction> {

        val status =
            inspector.inspect(server)

        val actions =
            advisor.advise(status)

        OptimizationActionStore.save(actions)

        return actions
    }
}