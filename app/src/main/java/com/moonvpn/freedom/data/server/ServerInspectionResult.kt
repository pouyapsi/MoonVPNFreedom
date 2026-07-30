package com.moonvpn.freedom.data.server

data class ServerInspectionResult(
    val reachable: Boolean,
    val os: String? = null,
    val kernel: String? = null,
    val architecture: String? = null,
    val bbrEnabled: Boolean? = null,
    val message: String = ""
)