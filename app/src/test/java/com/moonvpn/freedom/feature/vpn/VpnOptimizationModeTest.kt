package com.moonvpn.freedom.feature.vpn

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VpnOptimizationModeTest {
    @Test
    fun everydayConnectionNeverChangesTheServer() {
        assertFalse(VpnOptimizationMode.CONNECTION_ONLY.changesServer)
    }

    @Test
    fun diagnosticFlowKeepsServerOptimizationEnabled() {
        assertTrue(VpnOptimizationMode.CLIENT_AND_SERVER.changesServer)
    }
}
