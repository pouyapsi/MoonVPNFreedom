package com.moonvpn.freedom.data.ssh

import com.moonvpn.freedom.data.server.ServerConnectionInfo

interface SshClientRepository {

    suspend fun testConnection(
        server: ServerConnectionInfo
    ): SshConnectionResult
}