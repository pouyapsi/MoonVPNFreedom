package com.moonvpn.freedom.feature.connection

import com.moonvpn.freedom.data.server.ServerRepository
import com.moonvpn.freedom.data.server.ServerRepositoryProvider

class ConnectionCheckController(
    private val repository: ServerRepository =
        ServerRepositoryProvider.repository
) {

    private val service =
        ConnectionCheckService(repository)

    suspend fun checkDirect():
        ConnectionCheckResult {

        return service.check(
            ConnectionRoute.DIRECT
        )
    }

    suspend fun checkRelay():
        ConnectionCheckResult {

        return service.check(
            ConnectionRoute.RELAY
        )
    }
}