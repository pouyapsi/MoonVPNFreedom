package com.moonvpn.freedom.data.network

import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.Session
import com.moonvpn.freedom.data.ssh.SshSessionPool
import com.moonvpn.freedom.data.ssh.SshConnectionPurpose
import java.io.ByteArrayOutputStream
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets
import android.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

class SshCommandExecutor(
    private val purpose: SshConnectionPurpose = SshConnectionPurpose.SERVER_MANAGEMENT
) {

    suspend fun execute(
        server: ServerConnectionInfo,
        command: String
    ): String {

        val result =
            executeDetailed(
                server = server,
                command = command
            )

        if (!result.success) {
            throw IllegalStateException(
                result.error
                    ?: result.stderr
                    .ifBlank { "SSH command failed." }
            )
        }

        return result.stdout
    }

    suspend fun executeDetailed(
        server: ServerConnectionInfo,
        command: String,
        timeoutSeconds: Long = DEFAULT_COMMAND_TIMEOUT_SECONDS,
        standardInput: String? = null
    ): SshCommandResult = withContext(Dispatchers.IO) {
        for (attempt in 1..CONNECT_ATTEMPTS) {
            var session: Session? = null
            var channel: ChannelExec? = null
            val stdout = ByteArrayOutputStream()
            val stderr = ByteArrayOutputStream()
            var commandStarted = false

            try {
                session = SshSessionPool.getOrConnect(
                    username = server.username,
                    password = server.password,
                    host = server.host,
                    port = server.port,
                    timeoutMillis = CONNECTION_TIMEOUT_MILLIS,
                    purpose = purpose
                )

                channel = (session.openChannel("exec") as ChannelExec).apply {
                    setCommand(command)
                    setInputStream(
                        standardInput?.let {
                            ByteArrayInputStream(it.toByteArray(StandardCharsets.UTF_8))
                        }
                    )
                    setOutputStream(stdout)
                    setErrStream(stderr)
                }
                channel.connect(CONNECTION_TIMEOUT_MILLIS)
                commandStarted = true

                val deadlineNanos = System.nanoTime() + timeoutSeconds * 1_000_000_000L
                while (!channel.isClosed && System.nanoTime() < deadlineNanos) {
                    currentCoroutineContext().ensureActive()
                    Thread.sleep(POLL_INTERVAL_MILLIS)
                }

                val timedOut = !channel.isClosed
                val exitCode = channel.exitStatus.takeUnless { timedOut || it < 0 }
                return@withContext SshCommandResult(
                    success = !timedOut && exitCode == 0,
                    exitCode = exitCode,
                    stdout = stdout.toString(StandardCharsets.UTF_8.name()),
                    stderr = stderr.toString(StandardCharsets.UTF_8.name()),
                    error = if (timedOut) {
                        "SSH command timed out after $timeoutSeconds seconds."
                    } else {
                        null
                    }
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                SshSessionPool.invalidate(session)
                val shouldRetry = !commandStarted &&
                    attempt < CONNECT_ATTEMPTS &&
                    isTransientConnectionError(error)
                if (shouldRetry) {
                    Thread.sleep(RETRY_DELAY_MILLIS * attempt)
                    continue
                }
                return@withContext SshCommandResult(
                    success = false,
                    exitCode = null,
                    stdout = stdout.toString(StandardCharsets.UTF_8.name()),
                    stderr = stderr.toString(StandardCharsets.UTF_8.name()),
                    error = friendlyConnectionError(error)
                )
            } finally {
                runCatching { channel?.disconnect() }
            }
        }

        SshCommandResult(
            success = false,
            exitCode = null,
            stdout = "",
            stderr = "",
            error = "SSH connection failed after retrying."
        )
    }

    suspend fun executeDetailedAsRoot(
        server: ServerConnectionInfo,
        command: String,
        timeoutSeconds: Long = DEFAULT_COMMAND_TIMEOUT_SECONDS,
        standardInput: String? = null
    ): SshCommandResult {
        if (server.username == "root") {
            return executeDetailed(server, command, timeoutSeconds, standardInput)
        }

        val encodedCommand = Base64.encodeToString(
            command.toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP
        )
        return executeDetailed(
            server = server,
            command = "sudo -S -p '' bash -c 'eval \"\$(echo $encodedCommand | base64 -d)\"'",
            timeoutSeconds = timeoutSeconds,
            standardInput = buildString {
                append(server.password)
                append('\n')
                if (standardInput != null) append(standardInput)
            }
        )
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
                "The SSH port did not answer in time. Check the server address, port, firewall and mobile network."
            raw.contains("EC AlgorithmParameters", ignoreCase = true) ||
                raw.contains("Algorithm negotiation fail", ignoreCase = true) ||
                raw.contains("NoSuchAlgorithmException", ignoreCase = true) ->
                "The server and this device could not agree on a secure SSH algorithm. Update the app or the server SSH configuration."
            raw.contains("Connection refused", ignoreCase = true) ->
                "The server refused the SSH connection. Confirm that SSH is running on this port."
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

    private companion object {
        const val CONNECTION_TIMEOUT_MILLIS = 75_000
        const val POLL_INTERVAL_MILLIS = 50L
        const val DEFAULT_COMMAND_TIMEOUT_SECONDS = 300L
        const val CONNECT_ATTEMPTS = 3
        const val RETRY_DELAY_MILLIS = 1_500L
    }
}
