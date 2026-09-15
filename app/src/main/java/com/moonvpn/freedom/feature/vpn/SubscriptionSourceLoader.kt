package com.moonvpn.freedom.feature.vpn

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

object SubscriptionSourceLoader {
    suspend fun load(input: String): String = withContext(Dispatchers.IO) {
        val value = input.trim()
        require(value.isNotBlank()) { "Subscription URL or content is required." }
        if (!value.startsWith("https://", ignoreCase = true)) return@withContext value
        fetch(value)
    }

    private fun fetch(initialUrl: String): String {
        var current = initialUrl
        repeat(4) {
            require(URI(current).scheme.equals("https", true)) { "Only HTTPS subscription URLs are accepted." }
            val connection = URL(current).openConnection() as HttpURLConnection
            connection.connectTimeout = 12_000
            connection.readTimeout = 20_000
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Accept", "text/plain, application/json")
            connection.setRequestProperty("User-Agent", "MoonGate/1.0")
            try {
                if (connection.responseCode in 300..399) {
                    val location = connection.getHeaderField("Location")
                        ?: error("Subscription redirect has no destination.")
                    current = URI(current).resolve(location).toString()
                    return@repeat
                }
                check(connection.responseCode == 200) { "Subscription endpoint returned ${connection.responseCode}." }
                val expected = connection.contentLengthLong
                check(expected < 0 || expected <= MAX_BYTES) { "Subscription is too large." }
                val bytes = connection.inputStream.use { input ->
                    val output = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        check(output.size() + count <= MAX_BYTES) { "Subscription is too large." }
                        output.write(buffer, 0, count)
                    }
                    output.toByteArray()
                }
                return bytes.toString(Charsets.UTF_8)
            } finally {
                connection.disconnect()
            }
        }
        error("Too many subscription redirects.")
    }

    private const val MAX_BYTES = 4 * 1024 * 1024
}
