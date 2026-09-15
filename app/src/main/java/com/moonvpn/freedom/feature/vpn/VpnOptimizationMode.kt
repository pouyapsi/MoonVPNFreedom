package com.moonvpn.freedom.feature.vpn

enum class VpnOptimizationMode(val changesServer: Boolean) {
    CONNECTION_ONLY(false),
    CLIENT_AND_SERVER(true)
}
