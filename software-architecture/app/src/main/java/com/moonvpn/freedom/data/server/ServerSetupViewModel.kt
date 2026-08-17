package com.moonvpn.freedom.feature.server

import androidx.lifecycle.ViewModel
import com.moonvpn.freedom.data.server.ServerRepository
import com.moonvpn.freedom.data.server.ServerRepositoryProvider
import com.moonvpn.freedom.data.server.ServerSetupService
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted

class ServerSetupViewModel(
    private val repository: ServerRepository =
        ServerRepositoryProvider.repository
) : ViewModel() {

    private val service =
        ServerSetupService(repository)

    val state: StateFlow<ServerSetupState> =
        repository.state
            .map {
                ServerSetupState(
                    server = it.mainServer,
                    saved = it.mainServer != null
                )
            }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5_000),
                ServerSetupState()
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