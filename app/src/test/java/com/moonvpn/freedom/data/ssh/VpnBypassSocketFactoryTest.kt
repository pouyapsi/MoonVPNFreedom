package com.moonvpn.freedom.data.ssh

import com.moonvpn.freedom.data.network.VpnSocketProtection
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.net.ServerSocket

class VpnBypassSocketFactoryTest {
    @Test fun connectsNormallyWhenNoVpnIsRunning() {
        VpnSocketProtection.clear()
        ServerSocket(0).use { server ->
            VpnBypassSocketFactory.createSocket("127.0.0.1", server.localPort).use {
                assertTrue(it.isConnected)
            }
        }
    }

    @Test fun createsFileDescriptorBeforeProtection() {
        ServerSocket(0).use { server ->
            var observedBoundSocket = false
            VpnSocketProtection.install { socket ->
                observedBoundSocket = socket.isBound
                true
            }
            try {
                VpnBypassSocketFactory.createSocket("127.0.0.1", server.localPort).use {
                    assertTrue(it.isConnected)
                }
                assertTrue(observedBoundSocket)
            } finally {
                VpnSocketProtection.clear()
            }
        }
    }

    @Test fun rejectedProtectionClosesTheSocket() {
        var observed: java.net.Socket? = null
        VpnSocketProtection.install { socket ->
            observed = socket
            false
        }
        try {
            try {
                VpnBypassSocketFactory.createSocket("127.0.0.1", 1)
                fail("A rejected VPN exemption must stop SSH before connect.")
            } catch (_: java.io.IOException) {
                assertTrue(observed?.isClosed == true)
            }
        } finally {
            VpnSocketProtection.clear()
        }
    }
}
