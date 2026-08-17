package com.moonvpn.freedom.data.network

data class PathSelectionResult(
    val selectedPath: ConnectionPath,
    val direct: NetworkQualityTestResult,
    val relay: NetworkQualityTestResult? = null,
    val reason: String
)
