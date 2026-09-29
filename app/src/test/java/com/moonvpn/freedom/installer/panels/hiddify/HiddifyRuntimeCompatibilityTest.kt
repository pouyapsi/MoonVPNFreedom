package com.moonvpn.freedom.installer.panels.hiddify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HiddifyRuntimeCompatibilityTest {
    @Test fun keepsStableReleaseChannelWhileAuditingVersion13Layout() {
        assertEquals("release", HiddifyRuntimeCompatibility.INSTALL_CHANNEL)
        assertEquals("12.3.3", HiddifyRuntimeCompatibility.LAST_VERIFIED_STABLE)
        assertEquals("13.0.0b10", HiddifyRuntimeCompatibility.LAST_AUDITED_PRERELEASE)
        assertFalse(HiddifyRuntimeCompatibility.INSTALL_CHANNEL.contains("beta", ignoreCase = true))
    }

    @Test fun supportsStableAndVersion13RuntimePaths() {
        val helpers = HiddifyRuntimeCompatibility.shellHelpers
        assertTrue(helpers.contains("services/panel"))
        assertTrue(helpers.contains("hiddify-panel"))
        assertTrue(helpers.contains("scripts/apply_configs.sh"))
        assertTrue(helpers.contains("base/apply_configs.sh"))
        assertTrue(helpers.contains("scripts/restart.sh"))
        assertTrue(helpers.contains("base/restart.sh"))
        assertTrue(helpers.contains("main/common/download.sh"))
        assertTrue(helpers.contains("main/scripts/common/download.sh"))
    }
}
