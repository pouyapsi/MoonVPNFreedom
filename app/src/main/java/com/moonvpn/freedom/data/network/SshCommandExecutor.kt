package com.moonvpn.freedom.data.network

import com.moonvpn.freedom.data.server.ServerConnectionInfo
import org.apache.sshd.client.SshClient
import org.apache.sshd.client.channel.ClientChannel
import org.apache.sshd.client.channel.ClientChannelEvent
import org.apache.sshd.client.session.ClientSession
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.time.Duration
import java.util.EnumSet
import java.util.concurrent.TimeUnit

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
        timeoutSeconds: Long = 30
    ): SshCommandResult {

        val client =
            SshClient.setUpDefaultClient()

        return try {

            client.start()

            val session =
                client.connect(
                    server.username,
                    server.host,
                    server.port
                )
                    .verify(10, TimeUnit.SECONDS)
                    .session

            try {

                authenticate(
                    session = session,
                    password = server.password
                )

                val stdout =
                    ByteArrayOutputStream()

                val stderr =
                    ByteArrayOutputStream()

                val channel =
                    session.createExecChannel(
                        command
                    )

                try {

                    channel.out =
                        stdout

                    channel.err =
                        stderr

                    channel.open()
                        .verify(
                            10,
                            TimeUnit.SECONDS
                        )

                    channel.waitFor(
                        EnumSet.of(
                            ClientChannelEvent.CLOSED,
                            ClientChannelEvent.EOF
                        ),
                        Duration.ofSeconds(timeoutSeconds)
                    )

                    val exitCode =
                        channel.exitStatus

                    val output =
                        stdout.toString(
                            StandardCharsets.UTF_8.name()
                        )

                    val error =
                        stderr.toString(
                            StandardCharsets.UTF_8.name()
                        )

                    SshCommandResult(
                        success =
                            exitCode == 0,
                        exitCode = exitCode,
                        stdout = output,
                        stderr = error,
                        error =
                            if (exitCode == null) {
                                "SSH command timed out after $timeoutSeconds seconds."
                            } else {
                                null
                            }
                    )

                } finally {
                    channel.close(false)
                }

            } finally {
                session.close()
            }

        } catch (e: Exception) {

            SshCommandResult(
                success = false,
                exitCode = null,
                stdout = "",
                stderr = "",
                error =
                    e.message
                        ?: "SSH connection failed."
            )

        } finally {
            client.stop()
        }
    }

    private fun authenticate(
        session: ClientSession,
        password: String
    ) {
        session.addPasswordIdentity(password)

        session.auth()
            .verify(
                10,
                TimeUnit.SECONDS
            )
    }
}
