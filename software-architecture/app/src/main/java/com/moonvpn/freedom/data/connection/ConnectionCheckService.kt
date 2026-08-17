package com.moonvpn.freedom.data.connection

import com.moonvpn.freedom.data.server.ConnectionTarget

class ConnectionCheckService(
    private val repository: ConnectionCheckRepository =
        ConnectionCheckRepositoryImpl()
) {

    suspend fun check(
        target: ConnectionTarget
    ): ConnectionCheckResult {
        return repository.check(target)
    }
}