package com.moonvpn.freedom.feature.vpn

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay

internal object VpnReconnectCoordinator {
    suspend fun reconnect(
        context: Context,
        candidate: XrayCandidate,
        progress: suspend (String) -> Unit
    ) {
        var lastFailure: Throwable? = null
        repeat(MAX_ATTEMPTS) { index ->
            if (index > 0) {
                progress("VPN reconnect retry ${index + 1}/$MAX_ATTEMPTS…")
            }
            try {
                val session = InternalVpnController.start(context, candidate)
                InternalVpnController.awaitConnected(session, timeoutMs = CONNECT_TIMEOUT_MS)
                VpnNetworkAwaiter.await(context, timeoutMs = NETWORK_TIMEOUT_MS)
                return
            } catch (timeout: TimeoutCancellationException) {
                lastFailure = timeout
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                lastFailure = error
            }
            resetFailedAttempt(context)
        }
        throw IllegalStateException(
            "The same VPN profile did not become ready after $MAX_ATTEMPTS attempts: " +
                failureMessage(lastFailure)
        )
    }

    private suspend fun resetFailedAttempt(context: Context) {
        InternalVpnController.stop(context)
        runCatching { InternalVpnController.awaitIdle(timeoutMs = 20_000) }
        runCatching { DirectNetworkAwaiter.await(context) }
        delay(1_500)
    }

    private fun failureMessage(error: Throwable?): String = error?.message
        ?.trim()
        ?.takeIf(String::isNotBlank)
        ?.replace(Regex("[\\r\\n\\t]"), " ")
        ?.take(160)
        ?: "connection timeout"

    private const val MAX_ATTEMPTS = 2
    private const val CONNECT_TIMEOUT_MS = 45_000L
    private const val NETWORK_TIMEOUT_MS = 15_000L
}
