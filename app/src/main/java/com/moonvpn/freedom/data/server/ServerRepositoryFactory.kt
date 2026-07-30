package com.moonvpn.freedom.data.server

object ServerRepositoryFactory {

    fun get(): ServerRepository {
        return ServerRepositoryProvider.repository
    }
}