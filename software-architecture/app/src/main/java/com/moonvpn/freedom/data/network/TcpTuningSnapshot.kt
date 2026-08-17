package com.moonvpn.freedom.data.network

data class TcpTuningSnapshot(
    val congestionControl: String?,
    val qdisc: String?,
    val mtuProbing: String? = null,
    val tcpFastOpen: String? = null,
    val keepaliveTime: String? = null,
    val keepaliveInterval: String? = null,
    val keepaliveProbes: String? = null,
    val persistentConfigExisted: Boolean = false,
    val persistentConfigBase64: String? = null,
    val capturedAt: Long =
        System.currentTimeMillis()
)
