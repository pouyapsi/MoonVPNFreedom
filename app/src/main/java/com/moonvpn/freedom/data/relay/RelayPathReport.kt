package com.moonvpn.freedom.data.relay

import com.moonvpn.freedom.data.network.NetworkQualityResult

data class RelayPathReport(
    val relayToServer: RelayServerPathResult,
    val clientToRelay: NetworkQualityResult
)