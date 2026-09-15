package com.moonvpn.freedom.data.network

import java.net.Socket

/** Lets management sockets bypass the TUN while user benchmark traffic stays inside it. */
internal object VpnSocketProtection {
    @Volatile private var protector: ((Socket) -> Boolean)? = null

    fun install(callback: (Socket) -> Boolean) { protector = callback }
    fun clear() { protector = null }
    fun protectIfAvailable(socket: Socket): Boolean {
        // Capture once: a new SSH session may span VPN start/stop callbacks.
        val callback = protector ?: return true
        return callback(socket)
    }
}
