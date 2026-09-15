package com.moonvpn.freedom.data.optimization

import com.moonvpn.freedom.data.network.NetworkQualityTestResult
import com.moonvpn.freedom.data.network.PathSelectionResult
import com.moonvpn.freedom.data.server.ServerInspectionResult
import com.moonvpn.freedom.data.network.NetworkCapabilities
import com.moonvpn.freedom.data.relay.RelayPathReport

data class OptimizationReport(
    val serverInspection: ServerInspectionResult,
    val networkCapabilities: NetworkCapabilities?,
    val directTest: NetworkQualityTestResult,
    val relayTest: RelayPathReport?,
    val pathSelection: PathSelectionResult
)
