package com.moonvpn.freedom.installer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class PanelInstallerRegistryTest {
    @Test
    fun everySelectablePanelHasAnExecutableAdapter() {
        val registered = PanelType.entries.mapNotNull { panel ->
            PanelInstallerRegistry.adapterFor(panel)?.panel
        }.toSet()

        assertEquals(PanelType.entries.toSet(), registered)
        PanelType.entries.forEach { panel ->
            assertNotNull("$panel must have an installer adapter", PanelInstallerRegistry.adapterFor(panel))
        }
    }
}
