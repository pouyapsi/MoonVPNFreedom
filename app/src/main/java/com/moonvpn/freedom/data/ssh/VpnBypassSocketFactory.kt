package com.moonvpn.freedom.data.ssh

import com.jcraft.jsch.SocketFactory
import com.moonvpn.freedom.data.network.VpnSocketProtection
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket

/** Opens SSH outside the app-owned VPN so the connected server can still be managed. */
internal object VpnBypassSocketFactory : SocketFactory {
    override fun createSocket(host: String, port: Int): Socket {
        val socket = Socket()
        try {
            // Android's TCP Socket is lazy; bind before handing its FD to protect().
            socket.bind(InetSocketAddress(0))
            if (!VpnSocketProtection.protectIfAvailable(socket)) {
                throw IOException("Android could not exempt the SSH management socket from the VPN.")
            }
            socket.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
            return socket
        } catch (error: Exception) {
            runCatching { socket.close() }
            throw error
        }
    }

    override fun getInputStream(socket: Socket): InputStream = socket.getInputStream()
    override fun getOutputStream(socket: Socket): OutputStream = socket.getOutputStream()

    private const val CONNECT_TIMEOUT_MS = 75_000
}
