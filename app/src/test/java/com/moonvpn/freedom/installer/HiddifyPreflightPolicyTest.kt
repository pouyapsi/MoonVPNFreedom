package com.moonvpn.freedom.installer

import com.moonvpn.freedom.installer.panels.hiddify.HiddifyPreflightPolicy
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class HiddifyPreflightPolicyTest {
    @Test fun acceptsOnlyCleanSupportedHost() {
        assertNull(HiddifyPreflightPolicy.validate("ubuntu", "22.04", 1_500_000, 12_000_000, false))
        assertNotNull(HiddifyPreflightPolicy.validate("ubuntu", "24.04", 1_500_000, 12_000_000, false))
        assertNotNull(HiddifyPreflightPolicy.validate("ubuntu", "22.04", 1_500_000, 12_000_000, true))
    }

    @Test fun allowsOnlyMoonVpnOwnedHiddifyToResume() {
        assertNull(
            HiddifyPreflightPolicy.validate(
                "ubuntu", "22.04", 1_500_000, 12_000_000,
                conflictingServices = false,
                existingHiddify = true,
                ownedByMoonVpn = true
            )
        )
        assertNotNull(
            HiddifyPreflightPolicy.validate(
                "ubuntu", "22.04", 1_500_000, 12_000_000,
                conflictingServices = false,
                existingHiddify = true,
                ownedByMoonVpn = false
            )
        )
    }
}
