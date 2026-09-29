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
        }
    }

    @Test
    fun testingReleaseOffersHiddifyAndDefersUnfinishedPanels() {
        assertEquals(
            setOf(PanelType.MARZBAN, PanelType.PASARGUARD, PanelType.THREE_X_UI, PanelType.HIDDIFY),
            PanelCatalog.activeEntries.map { it.panel }.toSet()
        )
        assertTrue(PanelCatalog.futureEntries.none { it.panel == PanelType.HIDDIFY })
    }
}
