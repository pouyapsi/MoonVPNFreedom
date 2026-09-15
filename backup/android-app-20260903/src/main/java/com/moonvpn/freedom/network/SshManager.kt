package com.moonvpn.freedom.network

import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.Session
import com.moonvpn.freedom.data.ssh.SshSessionPool
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader

object SshManager {

    suspend fun executeCommand(
        host: String,
        port: Int = 22,
        username: String = "root",
        password: String,
        command: String,
        onLogReceived: (String) -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        var session: Session? = null
        var channel: ChannelExec? = null

        try {
            session = SshSessionPool.getOrConnect(
                username = username,
                password = password,
                host = host,
                port = port,
                timeoutMillis = 45_000
            )

            channel = session.openChannel("exec") as ChannelExec
            channel.setCommand(command)

            val inputStream = channel.inputStream
            val reader = BufferedReader(InputStreamReader(inputStream))

            channel.connect()

            var line: String?
            while (reader.readLine().also { line = it } != null) {
                line?.let { onLogReceived(it) }
            }

            channel.disconnect()
            true
        } catch (e: Exception) {
            SshSessionPool.invalidate(session)
            onLogReceived("SSH Error: ${e.localizedMessage}")
            channel?.disconnect()
            false
        }
    }
}
