package com.moonvpn.freedom.data.relay

import com.moonvpn.freedom.data.network.NetworkQualityTestResult

data class RelayPathReport(
    val relayToServer: RelayServerPathResult,
    val clientToRelay: NetworkQualityTestResult
)
