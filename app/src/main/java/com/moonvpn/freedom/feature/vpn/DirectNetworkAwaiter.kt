package com.moonvpn.freedom.feature.vpn

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.delay

internal object DirectNetworkAwaiter {
    suspend fun await(context: Context) {
        val manager = context.applicationContext
            .getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        repeat(150) {
            val capabilities = manager.activeNetwork?.let(manager::getNetworkCapabilities)
            if (InternalVpnController.state.value is VpnRuntimeState.Idle &&
                capabilities != null &&
                !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
                capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                return
            }
            delay(100)
        }
        error("Android did not restore the direct mobile/Wi-Fi network after VPN disconnect.")
    }
}
