package com.moonvpn.freedom.network

import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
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
            val jsch = JSch()
            session = jsch.getSession(username, host, port)
            session.setPassword(password)
            session.setConfig("StrictHostKeyChecking", "no")
            session.timeout = 15000
            session.connect()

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
            session.disconnect()
            true
        } catch (e: Exception) {
            onLogReceived("SSH Error: ${e.localizedMessage}")
            channel?.disconnect()
            session?.disconnect()
            false
        }
    }
}