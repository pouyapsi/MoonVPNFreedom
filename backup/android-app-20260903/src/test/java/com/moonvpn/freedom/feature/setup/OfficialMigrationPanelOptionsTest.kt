package com.moonvpn.freedom.feature.setup

import com.moonvpn.freedom.installer.PanelType
import org.junit.Assert.assertEquals
import org.junit.Test

class OfficialMigrationPanelOptionsTest {
    @Test
    fun `migration screen lists only Marzban to PasarGuard`() {
        assertEquals(listOf(PanelType.MARZBAN), OfficialMigrationPanelOptions.sources)
        assertEquals(
            listOf(PanelType.PASARGUARD),
            OfficialMigrationPanelOptions.targetsFor(PanelType.MARZBAN)
        )
        assertEquals(emptyList<PanelType>(), OfficialMigrationPanelOptions.targetsFor(PanelType.PASARGUARD))
        assertEquals(emptyList<PanelType>(), OfficialMigrationPanelOptions.targetsFor(PanelType.THREE_X_UI))
    }
}
