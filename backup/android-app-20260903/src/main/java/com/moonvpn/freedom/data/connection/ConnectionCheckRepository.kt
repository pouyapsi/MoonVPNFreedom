package com.moonvpn.freedom.data.connection

import com.moonvpn.freedom.data.server.ConnectionTarget

interface ConnectionCheckRepository {

    suspend fun check(
        target: ConnectionTarget
    ): ConnectionCheckResult
}