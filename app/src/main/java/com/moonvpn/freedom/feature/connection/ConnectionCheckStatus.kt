package com.moonvpn.freedom.feature.connection

enum class ConnectionCheckStatus {
    IDLE,
    CHECKING,
    MAIN_SERVER_READY,
    RELAY_READY,
    READY,
    ERROR
}