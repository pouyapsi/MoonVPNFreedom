package com.moonvpn.freedom.feature.connection

data class ConnectionCheckUiState(
    val checking: Boolean = false,
    val directResult: ConnectionCheckResult? = null,
    val relayResult: ConnectionCheckResult? = null,
    val error: String? = null
)