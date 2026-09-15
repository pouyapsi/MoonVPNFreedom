package com.moonvpn.freedom.data.network

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.io.EOFException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** Retries one interrupted transfer with a new HTTPS connection. */
internal object VpnProbeRetry {
    suspend fun <T> once(block: suspend () -> T): T {
        return try {
            block()
        } catch (error: Throwable) {
            if (error is CancellationException || !isRecoverable(error)) throw error
            delay(250)
            block()
        }
    }

    fun isRecoverable(error: Throwable): Boolean =
        generateSequence(error) { it.cause }.any { cause ->
            cause is SocketException || cause is SocketTimeoutException ||
                cause is EOFException || cause is UnknownHostException || RECOVERABLE.any {
                cause.message.orEmpty().contains(it, ignoreCase = true)
            }
        }

    private val RECOVERABLE = listOf(
        "socket closed", "connection reset", "broken pipe", "unexpected end of stream",
        "timed out", "timeout"
    )
}
