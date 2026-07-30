package com.moonvpn.freedom.data.network

import com.moonvpn.freedom.data.server.ServerConnectionInfo

class TcpTuningSnapshotService(
    private val inspector: TcpOptimizationInspector =
        TcpOptimizationInspector()
) {

    suspend fun capture(
        server: ServerConnectionInfo
    ): TcpTuningSnapshot {

        val status =
            inspector.inspect(server)

        return TcpTuningSnapshot(
            congestionControl =
                status.currentCongestionControl,
            qdisc =
                status.currentQdisc
        )
    }
}