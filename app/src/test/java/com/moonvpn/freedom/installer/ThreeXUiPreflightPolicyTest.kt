package com.moonvpn.freedom.installer

import com.moonvpn.freedom.installer.panels.threexui.ThreeXUiPreflightPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ThreeXUiPreflightPolicyTest {
    @Test fun acceptsSupportedCleanServer() {
        assertNull(ThreeXUiPreflightPolicy.validate("ubuntu", 1_000_000, 5_000_000, false))
    }

    @Test fun rejectsExistingXUiWithoutOverwritingIt() {
        assertEquals(
            "An x-ui based panel is already installed; it must be migrated or removed first.",
            ThreeXUiPreflightPolicy.validate("debian", 1_000_000, 5_000_000, true)
        )
    }

    @Test fun acceptsMoonVpnOwnedInstallForResume() {
        assertNull(
            ThreeXUiPreflightPolicy.validate(
                "ubuntu",
                1_000_000,
                5_000_000,
                existingXUi = true,
                ownedByMoonVpn = true
            )
        )
    }

    @Test fun rejectsInsufficientResources() {
        assertEquals("3x-ui requires at least 512 MB RAM.",
            ThreeXUiPreflightPolicy.validate("ubuntu", 200_000, 5_000_000, false))
        assertEquals("3x-ui requires at least 1.5 GB free disk space.",
            ThreeXUiPreflightPolicy.validate("ubuntu", 1_000_000, 500_000, false))
    }
}
