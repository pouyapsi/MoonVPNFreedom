package com.moonvpn.freedom.migration

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PasarGuardOwnerPreservationScriptTest {
    @Test
    fun `owner role repair only runs when roles table exists`() {
        val script = PasarGuardOwnerPreservationScript.shellBlock

        assertTrue(script.contains("current_tables"))
        assertTrue(script.contains("if \"role_id\" in columns and \"roles\" in current_tables:"))
        assertFalse(script.contains("if \"role_id\" in columns:\n"))
    }
}
