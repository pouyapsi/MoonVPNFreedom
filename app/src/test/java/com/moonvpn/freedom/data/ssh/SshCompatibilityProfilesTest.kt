package com.moonvpn.freedom.data.ssh

import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SshCompatibilityProfilesTest {
    @Test
    fun serverManagementStartsWithModernLibraryDefaults() {
        val first = SshCompatibilityProfiles
            .forPurpose(SshConnectionPurpose.SERVER_MANAGEMENT)
            .first()

        assertNull(first.serverHostKeys)
        assertNull(first.keyExchange)
        assertNull(first.ciphers)
        assertNull(first.macs)
    }

    @Test
    fun vpnOptimizationUsesAnIndependentConservativeFirstAttempt() {
        val first = SshCompatibilityProfiles
            .forPurpose(SshConnectionPurpose.VPN_OPTIMIZATION)
            .first()

        assertTrue(first.keyExchange.orEmpty().contains("diffie-hellman-group14-sha256"))
        assertTrue(first.serverHostKeys.orEmpty().contains("ssh-ed25519"))
    }

    @Test
    fun bothPurposesRetainAFallback() {
        SshConnectionPurpose.values().forEach { purpose ->
            assertTrue(SshCompatibilityProfiles.forPurpose(purpose).size >= 2)
        }
    }
}
