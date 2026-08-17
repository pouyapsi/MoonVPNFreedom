package com.moonvpn.freedom.data.network

data class PathScore(
    val path: ConnectionPath,
    val score: Double,
    val reason: String
)