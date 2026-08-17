package com.moonvpn.freedom.data.ssh

import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class SshClientRepositoryImpl : SshClientRepository {
    override suspend fun testConnection(
        server: ServerConnectionInfo
    ): SshConnectionResult = withContext(Dispatchers.IO) {
        var session: Session? = null
        try {
            session = JSch().getSession(server.username, server.host, server.port).apply {
                setPassword(server.password)
                setConfig("StrictHostKeyChecking", "no")
                serverAliveInterval = 5_000
                serverAliveCountMax = 3
                connect(CONNECTION_TIMEOUT_MILLIS)
            }
            SshConnectionResult(true, "SSH authentication successful.")
        } catch (error: Exception) {
            SshConnectionResult(false, error.message ?: "SSH connection failed.")
        } finally {
            runCatching { session?.disconnect() }
        }
    }

    private companion object {
        const val CONNECTION_TIMEOUT_MILLIS = 25_000
    }
}
