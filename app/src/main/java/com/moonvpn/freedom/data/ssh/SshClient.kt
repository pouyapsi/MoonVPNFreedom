package com.moonvpn.freedom.data.ssh

import com.moonvpn.freedom.data.model.ServerInfo
import com.jcraft.jsch.Session
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class SshClient {

    suspend fun testConnection(
    server: ServerInfo
    ): SshConnectionResult = withContext(Dispatchers.IO) {
        for (attempt in 1..CONNECT_ATTEMPTS) {
            var session: Session? = null
            try {
                session = SshSessionPool.getOrConnect(
                    username = server.sshUsername,
                    password = server.sshPassword,
                    host = server.ip,
                    port = server.sshPort,
                    timeoutMillis = CONNECTION_TIMEOUT_MILLIS
                )
                return@withContext SshConnectionResult(
                    success = session.isConnected,
                    message = if (session.isConnected) {
                        "SSH authentication successful."
                    } else {
                        "SSH connection closed before authentication completed."
                    }
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                SshSessionPool.invalidate(session)
                if (attempt < CONNECT_ATTEMPTS && isTransientConnectionError(error)) {
                    Thread.sleep(RETRY_DELAY_MILLIS * attempt)
                    continue
                }
                return@withContext SshConnectionResult(
                    success = false,
                    message = friendlyConnectionError(error)
                )
            }
        }

        SshConnectionResult(
            success = false,
            message = "SSH connection failed after retrying."
        )
    }

    private companion object {
        const val CONNECTION_TIMEOUT_MILLIS = 75_000
        const val CONNECT_ATTEMPTS = 3
        const val RETRY_DELAY_MILLIS = 1_500L
    }

    private fun friendlyConnectionError(error: Throwable): String {
        val raw = error.message.orEmpty()
        return when {
            raw.contains("Auth fail", ignoreCase = true) ->
                "SSH authentication failed. Check the username and password."
            raw.contains("socket is not established", ignoreCase = true) ||
                raw.contains("timeout", ignoreCase = true) ||
                raw.contains("session is down", ignoreCase = true) ||
                raw.contains("channel is not opened", ignoreCase = true) ||
                raw.contains("Broken pipe", ignoreCase = true) ||
                raw.contains("Connection reset", ignoreCase = true) ->
                "The SSH port did not answer in time. Check the address, port, firewall or mobile network and retry."
            raw.contains("EC AlgorithmParameters", ignoreCase = true) ||
                raw.contains("NoSuchAlgorithmException", ignoreCase = true) ->
                "The server offered an SSH algorithm that this Android runtime could not use. Retry with RSA-compatible SSH, or update the server SSH host keys."
            raw.contains("Connection refused", ignoreCase = true) ->
                "The server refused the connection. Confirm that the SSH service and port are active."
            raw.isNotBlank() -> raw
            else -> "SSH connection failed. Check the host, port and credentials."
        }
    }

    private fun isTransientConnectionError(error: Throwable): Boolean {
        val raw = error.message.orEmpty()
        return raw.contains("socket is not established", ignoreCase = true) ||
            raw.contains("timeout", ignoreCase = true) ||
            raw.contains("session is down", ignoreCase = true) ||
            raw.contains("channel is not opened", ignoreCase = true) ||
            raw.contains("Broken pipe", ignoreCase = true) ||
            raw.contains("Connection reset", ignoreCase = true)
    }
}
