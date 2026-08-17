package com.moonvpn.freedom.data.network

import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.Session
import com.moonvpn.freedom.data.ssh.SshSessionPool
import java.io.ByteArrayOutputStream
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets
import android.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

class SshCommandExecutor {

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
        timeoutSeconds: Long = 30,
        standardInput: String? = null
    ): SshCommandResult = withContext(Dispatchers.IO) {
        var session: Session? = null
        var channel: ChannelExec? = null
        val stdout = ByteArrayOutputStream()
        val stderr = ByteArrayOutputStream()

        try {
            session = SshSessionPool.getOrConnect(
                username = server.username,
                password = server.password,
                host = server.host,
                port = server.port,
                timeoutMillis = CONNECTION_TIMEOUT_MILLIS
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

            val deadlineNanos = System.nanoTime() + timeoutSeconds * 1_000_000_000L
            while (!channel.isClosed && System.nanoTime() < deadlineNanos) {
                currentCoroutineContext().ensureActive()
                Thread.sleep(POLL_INTERVAL_MILLIS)
            }

            val timedOut = !channel.isClosed
            val exitCode = channel.exitStatus.takeUnless { timedOut || it < 0 }
            SshCommandResult(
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
            SshCommandResult(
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

    suspend fun executeDetailedAsRoot(
        server: ServerConnectionInfo,
        command: String,
        timeoutSeconds: Long = 30,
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
                raw.contains("timeout", ignoreCase = true) ->
                "The SSH port did not answer in time. Check the server address, port, firewall and mobile network."
            raw.contains("EC AlgorithmParameters", ignoreCase = true) ||
                raw.contains("NoSuchAlgorithmException", ignoreCase = true) ->
                "The server offered an SSH algorithm that this Android runtime could not use. Retry with RSA-compatible SSH, or update the server SSH host keys."
            raw.contains("Connection refused", ignoreCase = true) ->
                "The server refused the SSH connection. Confirm that SSH is running on this port."
            raw.isNotBlank() -> raw
            else -> "SSH connection failed. Check the host, port and credentials."
        }
    }

    private companion object {
        const val CONNECTION_TIMEOUT_MILLIS = 45_000
        const val POLL_INTERVAL_MILLIS = 50L
    }
}
