package com.moonvpn.freedom.data.ssh

import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class SshCommandRepositoryImpl : SshCommandRepository {
    override suspend fun execute(
        server: ServerConnectionInfo,
        command: String
    ): SshCommandResult = withContext(Dispatchers.IO) {
        require(command.isNotBlank()) { "SSH command must not be empty." }
        var session: Session? = null
        var channel: ChannelExec? = null
        try {
            session = JSch().getSession(server.username, server.host, server.port).apply {
                setPassword(server.password)
                setConfig("StrictHostKeyChecking", "no")
                serverAliveInterval = 5_000
                serverAliveCountMax = 3
                connect(CONNECTION_TIMEOUT_MILLIS)
            }
            val stdout = ByteArrayOutputStream()
            val stderr = ByteArrayOutputStream()
            channel = (session.openChannel("exec") as ChannelExec).apply {
                setCommand(command)
                setOutputStream(stdout)
                setErrStream(stderr)
                connect(CONNECTION_TIMEOUT_MILLIS)
            }
            val deadline = System.currentTimeMillis() + COMMAND_TIMEOUT_MILLIS
            while (!channel.isClosed && System.currentTimeMillis() < deadline) {
                Thread.sleep(50)
            }
            if (!channel.isClosed) channel.disconnect()
            SshCommandResult(
                exitCode = channel.exitStatus.takeIf { it >= 0 } ?: -1,
                stdout = stdout.toString(Charsets.UTF_8.name()),
                stderr = stderr.toString(Charsets.UTF_8.name())
            )
        } finally {
            runCatching { channel?.disconnect() }
            runCatching { session?.disconnect() }
        }
    }

    private companion object {
        const val CONNECTION_TIMEOUT_MILLIS = 25_000
        const val COMMAND_TIMEOUT_MILLIS = 30_000L
    }
}
