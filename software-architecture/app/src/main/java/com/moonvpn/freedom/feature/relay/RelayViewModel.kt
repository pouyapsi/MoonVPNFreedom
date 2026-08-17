package com.moonvpn.freedom.feature.relay

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moonvpn.freedom.data.server.RelaySetupService
import com.moonvpn.freedom.data.server.ServerRepository
import com.moonvpn.freedom.data.server.ServerRepositoryProvider
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

class RelayViewModel(
    private val repository: ServerRepository =
        ServerRepositoryProvider.repository
) : ViewModel() {

    private val service =
        RelaySetupService(repository)

    val state: StateFlow<RelayState> =
        repository.state
            .map {
                RelayState(
                    relay = it.relayServer,
                    saved = it.relayServer != null
                )
            }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5_000),
                RelayState()
            )

    fun save(
        host: String,
        port: Int,
        sshUser: String,
        sshPassword: String
    ) {
        if (host.isBlank()) return
        if (sshUser.isBlank()) return
        if (sshPassword.isBlank()) return

        service.save(
            host = host,
            port = port,
            sshUser = sshUser,
            sshPassword = sshPassword
        )
    }
}