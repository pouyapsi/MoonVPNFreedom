package com.moonvpn.freedom.provisioning

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RelayTcpFallbackResultTest {
    @Test fun verifiedTcpFallbackSucceedsWhileExcludingUdpOnlyPorts() {
        val result = relayTcpFallbackResult(
            selectedPort = 22,
            tcpPorts = setOf(443, 39137, 48752),
            udpPorts = setOf(24202, 48752),
            successMessage = "Verified."
        )

        assertTrue(result.success)
        assertEquals(setOf(443, 39137, 48752), result.forwardedPorts)
        assertTrue("24202" in result.message)
        assertTrue("verified TCP configurations" in result.message)
    }

    @Test fun fallbackWithoutAnyTcpRouteCannotBeMarkedSuccessful() {
        val result = relayTcpFallbackResult(22, emptySet(), setOf(24202), "Checked.")
        assertTrue(!result.success)
        assertTrue(result.forwardedPorts.isEmpty())
    }
}
