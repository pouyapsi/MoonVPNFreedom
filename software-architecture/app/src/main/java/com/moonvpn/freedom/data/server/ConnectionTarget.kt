package com.moonvpn.freedom.data.server

sealed interface ConnectionTarget {

    data class Direct(
        val server: ServerConnectionInfo
    ) : ConnectionTarget

    data class ThroughRelay(
        val relay: RelayConnectionInfo,
        val server: ServerConnectionInfo
    ) : ConnectionTarget
}