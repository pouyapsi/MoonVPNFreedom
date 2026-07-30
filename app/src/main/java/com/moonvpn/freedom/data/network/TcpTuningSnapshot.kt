package com.moonvpn.freedom.data.network

data class TcpTuningSnapshot(
    val congestionControl: String?,
    val qdisc: String?,
    val capturedAt: Long =
        System.currentTimeMillis()
)