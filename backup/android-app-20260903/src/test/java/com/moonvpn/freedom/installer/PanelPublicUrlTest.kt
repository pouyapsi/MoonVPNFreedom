package com.moonvpn.freedom.installer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PanelPublicUrlTest {
    @Test
    fun buildsKnownPanelPaths() {
        assertEquals("https://vpn.example.com/dashboard/", PanelType.MARZBAN.publicUrl("vpn.example.com"))
        assertEquals(
            "https://vpn.example.com/pasarguard/",
            PanelType.PASARGUARD.publicUrl("https://vpn.example.com/")
        )
        assertNull(PanelType.PASARGUARD.publicUrl("  "))
        assertEquals("https://vpn.example.com/dashboard/", PanelType.MARZNESHIN.publicUrl("vpn.example.com"))
    }
}
