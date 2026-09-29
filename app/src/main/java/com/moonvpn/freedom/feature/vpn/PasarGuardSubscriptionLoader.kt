package com.moonvpn.freedom.feature.vpn

import com.moonvpn.freedom.data.model.ServerInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** PasarGuard-only recovery for transient mobile-to-subscription failures. */
object PasarGuardSubscriptionLoader {
    suspend fun load(input: String, server: ServerInfo?): String {
        if (!PasarGuardOptimizationPolicy.appliesTo(server) ||
            !input.trim().startsWith("https://", ignoreCase = true)
        ) {
            return SubscriptionSourceLoader.load(input)
        }

        var lastFailure: Throwable? = null
        repeat(MAX_ATTEMPTS) { attempt ->
            try {
                return SubscriptionSourceLoader.load(input)
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                if (!isTransientNetworkFailure(error) || attempt == MAX_ATTEMPTS - 1) throw error
                lastFailure = error
                delay(RETRY_DELAYS_MS[attempt])
            }
        }
        throw checkNotNull(lastFailure)
    }

    internal fun isTransientNetworkFailure(error: Throwable): Boolean {
        var current: Throwable? = error
        repeat(6) {
            when (current) {
                is SocketTimeoutException,
                is ConnectException,
                is NoRouteToHostException,
                is UnknownHostException,
                is SocketException,
                is InterruptedIOException -> return true
            }
            current = current?.cause ?: return false
        }
        return false
    }

    private const val MAX_ATTEMPTS = 3
    private val RETRY_DELAYS_MS = longArrayOf(750L, 1_750L)
}
