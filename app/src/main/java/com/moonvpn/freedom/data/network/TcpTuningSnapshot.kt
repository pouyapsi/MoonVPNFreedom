package com.moonvpn.freedom.data.network

data class TcpTuningSnapshot(
    val congestionControl: String?,
    val qdisc: String?,
    val persistentConfigExisted: Boolean = false,
    val persistentConfigBase64: String? = null,
    val activeQdiscSnapshotBase64: String? = null,
    val capturedAt: Long =
        System.currentTimeMillis()
)
