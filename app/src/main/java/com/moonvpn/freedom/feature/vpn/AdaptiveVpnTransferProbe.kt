package com.moonvpn.freedom.feature.vpn

import com.moonvpn.freedom.data.network.VpnHttpTransport
import com.moonvpn.freedom.data.network.VpnProbeDeadline
import com.moonvpn.freedom.data.network.VpnProbeRetry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.security.SecureRandom

/** Bounded transfer probes let the automatic search test several profiles without excessive traffic. */
internal class AdaptiveVpnTransferProbe(private val transport: VpnHttpTransport) {
    suspend fun latency(): Double = withContext(Dispatchers.IO) {
        val connection = transport.connection("/__down?bytes=0&moon=${System.nanoTime()}")
        val deadline = VpnProbeDeadline.arm(connection)
        try {
            val start = System.nanoTime()
            check(connection.responseCode == 200) { "VPN latency endpoint unavailable." }
            connection.inputStream.use { while (it.read() != -1) currentCoroutineContext().ensureActive() }
            (System.nanoTime() - start) / 1_000_000.0
        } finally { deadline.cancel(); connection.disconnect() }
    }

    suspend fun download(bytes: Int): Double = VpnProbeRetry.once { downloadOnce(bytes) }

    private suspend fun downloadOnce(bytes: Int): Double = withContext(Dispatchers.IO) {
        require(bytes in 64 * 1024..8 * 1024 * 1024)
        val connection = transport.connection("/__down?bytes=$bytes&moon=${System.nanoTime()}")
        val deadlineTask = VpnProbeDeadline.arm(connection)
        try {
            val start = System.nanoTime()
            check(connection.responseCode == 200) { "VPN download endpoint unavailable." }
            var received = 0L
            val buffer = ByteArray(32768)
            connection.inputStream.use { input ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    received += count
                    check(received <= bytes) { "Unexpected download payload." }
                }
            }
            check(received == bytes.toLong()) { "Incomplete VPN download." }
            bytes * 8_000_000.0 / (System.nanoTime() - start)
        } finally { deadlineTask.cancel(); connection.disconnect() }
    }

    suspend fun upload(bytes: Int): Double = VpnProbeRetry.once { uploadOnce(bytes) }

    private suspend fun uploadOnce(bytes: Int): Double = withContext(Dispatchers.IO) {
        require(bytes in 64 * 1024..2 * 1024 * 1024)
        val payload = ByteArray(bytes).also(SecureRandom()::nextBytes)
        val connection = transport.connection("/__up?moon=${System.nanoTime()}")
        val deadlineTask = VpnProbeDeadline.arm(connection)
        try {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setFixedLengthStreamingMode(bytes)
            connection.setRequestProperty("Content-Type", "application/octet-stream")
            val start = System.nanoTime()
            connection.outputStream.use { output ->
                for (offset in payload.indices step 32768) {
                    currentCoroutineContext().ensureActive()
                    output.write(payload, offset, minOf(32768, bytes - offset))
                }
            }
            check(connection.responseCode in 200..299) { "VPN upload was not accepted." }
            connection.inputStream.use { it.read(ByteArray(4096)) }
            bytes * 8_000_000.0 / (System.nanoTime() - start)
        } finally { deadlineTask.cancel(); connection.disconnect() }
    }
}
