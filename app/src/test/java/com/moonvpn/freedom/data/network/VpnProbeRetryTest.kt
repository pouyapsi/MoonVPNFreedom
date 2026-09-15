package com.moonvpn.freedom.data.network

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.SocketException
import javax.net.ssl.SSLHandshakeException

class VpnProbeRetryTest {
    @Test fun recognizesNestedSocketClosure() {
        assertTrue(VpnProbeRetry.isRecoverable(
            IllegalStateException("transfer failed", SocketException("Socket closed"))))
    }

    @Test fun doesNotTreatRouteMismatchAsTransient() {
        assertFalse(VpnProbeRetry.isRecoverable(
            IllegalStateException("The VPN route changed during measurement.")))
    }

    @Test fun doesNotBypassTlsFailure() {
        assertFalse(VpnProbeRetry.isRecoverable(SSLHandshakeException("certificate rejected")))
    }
}
