package com.moonvpn.freedom.feature.vpn

sealed interface VpnRuntimeState {
    data object Idle : VpnRuntimeState
    data object Stopping : VpnRuntimeState
    data class Starting(val sessionId: String, val label: String) : VpnRuntimeState
    data class Connected(val sessionId: String, val label: String) : VpnRuntimeState
    data class Failed(val sessionId: String, val message: String) : VpnRuntimeState
}
