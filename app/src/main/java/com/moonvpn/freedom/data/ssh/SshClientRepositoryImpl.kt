package com.moonvpn.freedom.data.ssh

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
            session = SshSessionPool.getOrConnect(
                username = server.username,
                password = server.password,
                host = server.host,
                port = server.port,
                timeoutMillis = CONNECTION_TIMEOUT_MILLIS
            )
            SshConnectionResult(true, "SSH authentication successful.")
        } catch (error: Exception) {
            SshSessionPool.invalidate(session)
            SshConnectionResult(false, error.message ?: "SSH connection failed.")
        } finally {
            // Keep the successful SSH session warm for later installation steps.
        }
    }

    private companion object {
        const val CONNECTION_TIMEOUT_MILLIS = 45_000
    }
}
