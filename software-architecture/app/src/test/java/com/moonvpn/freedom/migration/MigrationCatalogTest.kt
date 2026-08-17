package com.moonvpn.freedom.migration

import com.moonvpn.freedom.installer.PanelType
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class MigrationCatalogTest {
    @Test
    fun exposesDocumentedRoutesOnly() {
        assertNotNull(MigrationCatalog.route(PanelType.MARZBAN, PanelType.PASARGUARD))
        assertNotNull(MigrationCatalog.route(PanelType.MARZBAN, PanelType.REMNAWAVE))
        assertNotNull(MigrationCatalog.route(PanelType.MARZNESHIN, PanelType.REMNAWAVE))
        assertNull(MigrationCatalog.route(PanelType.PASARGUARD, PanelType.MARZBAN))
        assertNull(MigrationCatalog.route(PanelType.THREE_X_UI, PanelType.MARZBAN))
    }
}
