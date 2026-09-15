package com.moonvpn.freedom.data.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.security.SecureRandom

/** End-to-end HTTPS over VPN; fixed bounded payloads, verified byte counts, no credential transfer. */
internal class VpnTransferProbe(private val transport: VpnHttpTransport) {
    suspend fun latency(): Double = withContext(Dispatchers.IO) {
        val connection = transport.connection("/__down?bytes=0&moon=${System.nanoTime()}")
        val deadlineTask = VpnProbeDeadline.arm(connection)
        try {
            val start = System.nanoTime()
            check(connection.responseCode == 200) { "VPN latency endpoint unavailable." }
            connection.inputStream.use { while (it.read() != -1) currentCoroutineContext().ensureActive() }
            (System.nanoTime() - start) / 1_000_000.0
        } finally { deadlineTask.cancel(); connection.disconnect() }
    }

    suspend fun download(bytes: Int = 4 * 1024 * 1024): Double = withContext(Dispatchers.IO) {
        require(bytes in 32 * 1024..8 * 1024 * 1024)
        val connection = transport.connection("/__down?bytes=$bytes&moon=${System.nanoTime()}")
        val deadlineTask = VpnProbeDeadline.arm(connection)
        try {
            val start = System.nanoTime()
            val deadline = start + 45_000_000_000L
            check(connection.responseCode == 200) { "VPN download endpoint unavailable." }
            var received = 0L
            val buffer = ByteArray(32768)
            connection.inputStream.use { input ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    check(System.nanoTime() < deadline) { "VPN download timed out." }
                    val size = input.read(buffer)
                    if (size < 0) break
                    received += size
                    check(received <= bytes) { "Unexpected download payload." }
                }
            }
            check(received == bytes.toLong()) { "Incomplete VPN download." }
            bytes * 8_000_000.0 / (System.nanoTime() - start)
        } finally { deadlineTask.cancel(); connection.disconnect() }
    }

    suspend fun upload(bytes: Int = 1024 * 1024): Double = withContext(Dispatchers.IO) {
        require(bytes in 16 * 1024..2 * 1024 * 1024)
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
                    check(System.nanoTime() - start < 45_000_000_000L) { "VPN upload timed out." }
                    output.write(payload, offset, minOf(32768, bytes - offset))
                }
            }
            check(connection.responseCode in 200..299) { "VPN upload was not accepted." }
            connection.inputStream.use { it.read(ByteArray(4096)) }
            bytes * 8_000_000.0 / (System.nanoTime() - start)
        } finally { deadlineTask.cancel(); connection.disconnect() }
    }
}
