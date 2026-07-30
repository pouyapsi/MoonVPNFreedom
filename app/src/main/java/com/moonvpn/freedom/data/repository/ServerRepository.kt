package com.moonvpn.freedom.data.repository

import com.moonvpn.freedom.data.server.RelayConnectionInfo
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.data.server.ServerSetupState

object ServerRepository {

    private var state = ServerSetupState()

    fun getState(): ServerSetupState {
        return state
    }

    fun setServer(server: ServerConnectionInfo) {
        state = state.copy(
            server = server
        )
    }

    fun setRelay(relay: RelayConnectionInfo) {
        state = state.copy(
            relay = relay,
            relayEnabled = true
        )
    }

    fun disableRelay() {
        state = state.copy(
            relayEnabled = false
        )
    }

    fun clearRelay() {
        state = state.copy(
            relay = null,
            relayEnabled = false
        )
    }

    fun clear() {
        state = ServerSetupState()
    }
}