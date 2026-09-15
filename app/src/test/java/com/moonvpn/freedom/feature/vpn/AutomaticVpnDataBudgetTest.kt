package com.moonvpn.freedom.feature.vpn

import org.junit.Assert.assertTrue
import org.junit.Test

class AutomaticVpnDataBudgetTest {
    @Test fun worstCaseRelayPayloadIncludingRetriesStaysBelowTenMiB() {
        assertTrue(AutomaticVpnDataBudget.maximumPayloadBytes(withRelay = true) <= 10L * 1024 * 1024)
    }
}
