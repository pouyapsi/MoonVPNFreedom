package com.moonvpn.freedom.data.network

import com.moonvpn.freedom.data.server.ServerConnectionInfo
import kotlinx.coroutines.flow.StateFlow

interface NetworkQualityRepository {

    val state: StateFlow<NetworkQualityState>

    fun test(
        server: ServerConnectionInfo
    )

    fun clear()
}