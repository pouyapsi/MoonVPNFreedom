package com.moonvpn.freedom.data.network

import com.moonvpn.freedom.data.optimization.OptimizationAction
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import kotlinx.coroutines.flow.StateFlow

interface TcpOptimizationRepository {

    val state: StateFlow<TcpOptimizationState>

    fun apply(
        server: ServerConnectionInfo,
        action: OptimizationAction
    )

    fun clear()
}