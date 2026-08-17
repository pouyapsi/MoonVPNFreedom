package com.moonvpn.freedom.data.optimization

import kotlinx.coroutines.flow.StateFlow

interface OptimizationRepository {

    val state: StateFlow<OptimizationState>

    fun start(
        server: com.moonvpn.freedom.data.server.ServerConnectionInfo,
        relay: com.moonvpn.freedom.data.server.RelayConnectionInfo? = null
    )

    fun clear()
}