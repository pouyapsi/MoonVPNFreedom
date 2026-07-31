package com.moonvpn.freedom.data.ssh

import com.moonvpn.freedom.data.server.ServerConnectionInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.sshd.client.SshClient
import org.apache.sshd.client.channel.ClientChannelEvent
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.time.Duration

class SshCommandRepositoryImpl : SshCommandRepository {

    override suspend fun execute(
        server: ServerConnectionInfo,
        command: String
    ): SshCommandResult = withContext(Dispatchers.IO) {

        require(command.isNotBlank()) {
            "SSH command must not be empty."
        }

        val client = SshClient.setUpDefaultClient()

        try {
            client.start()

            client.connect(
                server.username,
                server.host,
                server.port
            ).verify(Duration.ofSeconds(10)).session.use { session ->

                session.addPasswordIdentity(server.password)

                session.auth()
                    .verify(Duration.ofSeconds(10))

                val stdout = ByteArrayOutputStream()
                val stderr = ByteArrayOutputStream()

                session.createExecChannel(command).use { channel ->

                    channel.out = stdout
                    channel.err = stderr

                    channel.open()
                        .verify(Duration.ofSeconds(10))

                    channel.waitFor(
                        setOf(ClientChannelEvent.CLOSED),
                        Duration.ofSeconds(30)
                    )

                    SshCommandResult(
                        exitCode = channel.exitStatus ?: -1,
                        stdout = stdout.toString(
                            StandardCharsets.UTF_8.name()
                        ),
                        stderr = stderr.toString(
                            StandardCharsets.UTF_8.name()
                        )
                    )
                }
            }
        } finally {
            client.stop()
        }
    }
}
