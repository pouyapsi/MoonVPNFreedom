package com.moonvpn.freedom.data.ssh

import com.moonvpn.freedom.data.server.ServerConnectionInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.sshd.client.SshClient
import org.apache.sshd.client.session.ClientSession
import java.time.Duration

class SshClientRepositoryImpl : SshClientRepository {

    override suspend fun testConnection(
        server: ServerConnectionInfo
    ): SshConnectionResult {

        return withContext(Dispatchers.IO) {

            val client = SshClient.setUpDefaultClient()

            try {
                client.start()

                client.connect(
                    server.username,
                    server.host,
                    server.port
                ).verify(
                    Duration.ofSeconds(10)
                )

                .session.use { session ->

                    session.addPasswordIdentity(
                        server.password
                    )

                    session.auth().verify(
                        Duration.ofSeconds(10)
                    )

                    SshConnectionResult(
                        success = true,
                        message = "SSH authentication successful."
                    )
                }

            } catch (e: Exception) {

                SshConnectionResult(
                    success = false,
                    message = e.message
                        ?: "SSH connection failed."
                )

            } finally {
                client.stop()
            }
        }
    }
}