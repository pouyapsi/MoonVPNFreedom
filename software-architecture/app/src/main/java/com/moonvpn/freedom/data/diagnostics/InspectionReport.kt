package com.moonvpn.freedom.data.diagnostics

import com.moonvpn.freedom.data.network.NetworkCapabilities
import com.moonvpn.freedom.data.server.ServerInspectionResult

data class InspectionReport(
    val server: ServerInspectionResult,
    val network: NetworkCapabilities? = null
)