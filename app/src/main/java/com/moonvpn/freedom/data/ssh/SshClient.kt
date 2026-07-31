package com.moonvpn.freedom.data.ssh

import com.moonvpn.freedom.data.model.ServerInfo
import org.apache.sshd.client.SshClient as ApacheSshClient
import org.apache.sshd.client.channel.ClientChannelEvent
import org.apache.sshd.client.session.ClientSession
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.time.Duration
import java.util.EnumSet

class SshClient {

    suspend fun testConnection(
        server: ServerInfo
    ): SshConnectionResult {

        val client = ApacheSshClient.setUpDefaultClient()

        return try {

            client.start()

            client.connect(
                server.sshUsername,
                server.ip,
                server.sshPort
            ).verify(Duration.ofSeconds(10))
                .session.use { session ->

                    session.addPasswordIdentity(server.sshPassword)

                    session.auth()
                        .verify(Duration.ofSeconds(10))

                    SshConnectionResult(
                        success = true,
                        message = "SSH authentication successful."
                    )
                }

        } catch (exception: Exception) {

            SshConnectionResult(
                success = false,
                message = exception.message
                    ?: "SSH connection failed."
            )

        } finally {

            client.stop()

        }
    }

    suspend fun executeCommand(
        session: ClientSession,
        command: String
    ): CommandResult {

        val stdout = ByteArrayOutputStream()
        val stderr = ByteArrayOutputStream()

        val channel = session.createExecChannel(command)

        channel.out = stdout
        channel.err = stderr

        channel.open().verify(Duration.ofSeconds(10))

        channel.waitFor(
            EnumSet.of(ClientChannelEvent.CLOSED),
            Duration.ofSeconds(30)
        )

        return CommandResult(
            exitCode = channel.exitStatus ?: -1,
            stdout = stdout.toString(StandardCharsets.UTF_8),
            stderr = stderr.toString(StandardCharsets.UTF_8)
        )
    }
}
