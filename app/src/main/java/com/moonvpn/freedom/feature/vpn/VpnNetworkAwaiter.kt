package com.moonvpn.freedom.feature.vpn

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.delay

internal object VpnNetworkAwaiter {
    suspend fun await(context: Context, timeoutMs: Long = 5_000) {
        val manager = context.applicationContext
            .getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        repeat((timeoutMs / POLL_INTERVAL_MS).toInt().coerceAtLeast(1)) {
            val capabilities = manager.activeNetwork?.let(manager::getNetworkCapabilities)
            if (InternalVpnController.state.value is VpnRuntimeState.Connected &&
                capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true) return
            delay(POLL_INTERVAL_MS)
        }
        error("Android did not publish the VPN network in time.")
    }

    private const val POLL_INTERVAL_MS = 100L
}
