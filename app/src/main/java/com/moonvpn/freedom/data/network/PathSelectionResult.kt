package com.moonvpn.freedom.data.network

data class PathSelectionResult(
    val selectedPath: ConnectionPath,
    val direct: NetworkQualityResult,
    val relay: NetworkQualityResult? = null,
    val reason: String
)