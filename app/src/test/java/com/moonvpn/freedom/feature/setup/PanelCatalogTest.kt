package com.moonvpn.freedom.feature.setup

import com.moonvpn.freedom.installer.PanelType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PanelCatalogTest {
    @Test
    fun catalogExplainsEverySelectablePanel() {
        assertEquals(PanelType.entries.toSet(), PanelCatalog.entries.map { it.panel }.toSet())
        PanelCatalog.entries.forEach {
            assertTrue(it.capabilities.isNotEmpty())
            assertTrue(it.requirements.isNotEmpty())
            assertTrue(it.limitations.isNotEmpty())
        }
    }

    @Test
    fun freshInstallOffersAtLeastSixPanels() {
        assertTrue(PanelCatalog.entries.size >= 6)
    }
}
