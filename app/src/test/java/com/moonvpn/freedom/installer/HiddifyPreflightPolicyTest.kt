package com.moonvpn.freedom.installer

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class HiddifyPreflightPolicyTest {
    @Test fun acceptsOnlyCleanSupportedHost() {
        assertNull(HiddifyPreflightPolicy.validate("ubuntu", "22.04", 1_500_000, 12_000_000, false))
        assertNotNull(HiddifyPreflightPolicy.validate("ubuntu", "24.04", 1_500_000, 12_000_000, false))
        assertNotNull(HiddifyPreflightPolicy.validate("ubuntu", "22.04", 1_500_000, 12_000_000, true))
    }
}
