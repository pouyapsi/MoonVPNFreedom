package com.moonvpn.freedom.data.ssh

import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import kotlinx.coroutines.CancellationException

/** Read-only warmup; lack of management access must not prevent selecting a VPN. */
internal class SshManagementPreparation(
    private val probe: suspend (ServerConnectionInfo) -> Boolean = {
        SshCommandExecutor().executeDetailed(it, "true", timeoutSeconds = 30).success
    }
) {
    private val ready = mutableSetOf<String>()

    suspend fun prepare(server: ServerConnectionInfo): Boolean {
        ready.remove(key(server))
        val success = try {
            probe(server)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        }
        if (success) ready.add(key(server))
        return success
    }

    fun isReady(server: ServerConnectionInfo): Boolean = key(server) in ready

    private fun key(server: ServerConnectionInfo): String =
        "${server.username}@${server.host.trim()}:${server.port}"
}
