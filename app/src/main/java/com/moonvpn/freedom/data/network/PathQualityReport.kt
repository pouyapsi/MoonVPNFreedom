package com.moonvpn.freedom.data.network

data class PathQualityReport(
    val path: ConnectionPath,
    val result: NetworkQualityResult
)