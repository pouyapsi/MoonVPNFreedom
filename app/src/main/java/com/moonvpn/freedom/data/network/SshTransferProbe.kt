package com.moonvpn.freedom.data.network

import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.Session
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.data.ssh.SshSessionFactory
import com.moonvpn.freedom.data.ssh.SshConnectionPurpose
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.security.SecureRandom
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** A fresh TCP connection sees the newly applied congestion algorithm. Authentication is not timed. */
internal class SshTransferProbe(private val bytes: Int = 1024 * 1024) {
    suspend fun sample(server: ServerConnectionInfo): SshThroughputSample = withContext(Dispatchers.IO) {
        var session: Session? = null
        try {
            session = SshSessionFactory.connect(
                server.username,
                server.password,
                server.host,
                server.port,
                20_000,
                purpose = SshConnectionPurpose.VPN_OPTIMIZATION
            )
            SshThroughputSample(download(session), upload(session))
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            SshThroughputSample(null, null)
        } finally {
            session?.disconnect()
        }
    }

    private suspend fun download(session: Session): Double? {
        val channel = session.openChannel("exec") as ChannelExec
        val sink = TransferCounter()
        try {
            channel.setCommand("head -c $bytes /dev/urandom")
            channel.setInputStream(null)
            channel.setOutputStream(sink)
            channel.setErrStream(ByteArrayOutputStream())
            channel.connect(10_000)
            if (!awaitCompletion(channel) || sink.total != bytes.toLong()) return null
            return sink.rate()
        } finally { channel.disconnect() }
    }

    private suspend fun upload(session: Session): Double? {
        val channel = session.openChannel("exec") as ChannelExec
        val payload = ByteArray(bytes).also(SecureRandom()::nextBytes)
        val reply = ByteArrayOutputStream()
        var started = 0L
        val source = object : ByteArrayInputStream(payload) {
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                if (started == 0L) started = System.nanoTime()
                return super.read(buffer, offset, length)
            }
        }
        try {
            channel.setCommand("wc -c")
            channel.setInputStream(source)
            channel.setOutputStream(reply)
            channel.setErrStream(ByteArrayOutputStream())
            channel.connect(10_000)
            if (!awaitCompletion(channel) || reply.toString().trim().toIntOrNull() != bytes || started == 0L) return null
            return bytes * 8_000_000.0 / (System.nanoTime() - started)
        } finally { channel.disconnect() }
    }

    private suspend fun awaitCompletion(channel: ChannelExec): Boolean {
        val deadline = System.nanoTime() + 30_000_000_000L
        while (!channel.isClosed && System.nanoTime() < deadline) delay(20)
        return channel.isClosed && channel.exitStatus == 0
    }

    private class TransferCounter : OutputStream() {
        @Volatile var total = 0L
        private var firstSize = 0
        private var firstAt = 0L
        private var lastAt = 0L
        override fun write(value: Int) = write(byteArrayOf(value.toByte()), 0, 1)
        @Synchronized override fun write(buffer: ByteArray, offset: Int, length: Int) {
            if (length == 0) return
            val now = System.nanoTime()
            if (total == 0L) { firstAt = now; firstSize = length }
            total += length
            lastAt = now
        }
        @Synchronized fun rate(): Double? = if (lastAt > firstAt && total > firstSize) {
            (total - firstSize) * 8_000_000.0 / (lastAt - firstAt)
        } else null
    }
}
