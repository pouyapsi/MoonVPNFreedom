package com.moonvpn.freedom.data.network

data class RemoteSystemInfo(
    val kernel: String,
    val architecture: String,
    val operatingSystem: String,
    val congestionControl: String?,
    val qdisc: String?
)