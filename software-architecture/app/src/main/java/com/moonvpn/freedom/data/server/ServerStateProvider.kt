package com.moonvpn.freedom.data.server

object ServerStateProvider {

    val repository: ServerRepository
        get() =
            ServerRepositoryProvider.repository

    val state
        get() =
            repository.state
}