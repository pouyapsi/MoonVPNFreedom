package com.moonvpn.freedom.installer

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PasarGuardInstallerAdapterTest {
    private val adapter = PasarGuardInstallerAdapter()

    @Test
    fun enforcesCurrentOwnerPasswordPolicy() {
        assertTrue(adapter.validOwnerPassword("ABcdefghij12!"))
        assertTrue(adapter.validOwnerPassword("12345678Ab@Owner"))
        assertFalse(adapter.validOwnerPassword("Abcdefghij1!"))
        assertFalse(adapter.validOwnerPassword("12345678AB"))
        assertFalse(adapter.validOwnerPassword("ABCDEFGHIJK1!"))
        assertFalse(adapter.validOwnerPassword("abcdefghijk1!"))
        assertFalse(adapter.validOwnerPassword("Abcdefghijkl!"))
    }
}
