package com.moonvpn.freedom.data.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.moonvpn.freedom.localization.localText
import java.net.HttpURLConnection
import java.net.URL

/** Verifies the active VPN, then lets Android route this UID through it normally. */
internal class VpnHttpTransport(context: Context) {
    private val manager = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private var selected: Network? = null

    fun resetNetworkSelection() {
        selected = null
    }

    fun requireVpn(): Network {
        val current = manager.activeNetwork
        check(current != null && manager.getNetworkCapabilities(current)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true) {
            localText("ابتدا با کانفیگ همین سرور VPN را وصل کنید؛ MoonGate نباید از VPN مستثنا باشد.",
                "First connect the VPN using this server. MoonGate must not be excluded from the VPN.")
        }
        check(selected == null || selected == current) {
            localText("شبکه هنگام آزمون عوض شد؛ نتیجه قابل مقایسه نیست.", "The network changed during the test; results cannot be compared.")
        }
        selected = current
        return current
    }

    fun connection(path: String): HttpURLConnection {
        requireVpn()
        return (URL("https://speed.cloudflare.com$path").openConnection() as HttpURLConnection).apply {
            connectTimeout = 12_000
            readTimeout = 15_000
            useCaches = false
            instanceFollowRedirects = false
            setRequestProperty("Cache-Control", "no-cache, no-store")
            setRequestProperty("Accept-Encoding", "identity")
            setRequestProperty("Connection", "close")
        }
    }

    fun trace(): Map<String, String> {
        val connection = connection("/cdn-cgi/trace?moon=${System.nanoTime()}")
        return try {
            check(connection.responseCode == 200) { "VPN trace endpoint unavailable." }
            connection.inputStream.bufferedReader().use { reader ->
                reader.readText().take(8192).lineSequence().mapNotNull {
                    if ('=' in it) it.substringBefore('=') to it.substringAfter('=') else null
                }.toMap()
            }
        } finally { connection.disconnect() }
    }
}
