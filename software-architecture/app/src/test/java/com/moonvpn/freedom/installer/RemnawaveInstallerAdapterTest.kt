package com.moonvpn.freedom.installer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemnawaveInstallerAdapterTest {
    private val adapter = RemnawaveInstallerAdapter()

    @Test fun enforcesOfficialAdministratorPasswordRules() {
        assertTrue(adapter.validAdminPassword("MoonFreedomSecurePassword2026"))
        assertFalse(adapter.validAdminPassword("12345678AB"))
        assertFalse(adapter.validAdminPassword("moonfreedomsecurepassword2026"))
    }

    @Test fun validatesHostCapacityAndConflicts() {
        assertNull(RemnawavePreflightPolicy.validate(2_000_000, 1_200_000, 22_000_000, true, false, 2))
        assertEquals("Remnawave Panel requires a server with at least 2 GB RAM.",
            RemnawavePreflightPolicy.validate(1_000_000, 900_000, 22_000_000, true, false, 2))
        assertEquals("Remnawave requires at least 1 GB available RAM before installation.",
            RemnawavePreflightPolicy.validate(2_000_000, 400_000, 22_000_000, true, false, 2))
        assertEquals("A required Remnawave port (1234, 3000, 3001, 6767 or 62052) is already in use.",
            RemnawavePreflightPolicy.validate(2_000_000, 1_200_000, 22_000_000, false, false, 2))
    }
}
