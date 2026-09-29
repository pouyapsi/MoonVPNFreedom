package com.moonvpn.freedom.data.remote

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StorePriceContractTest {
    @Test
    fun `accepts the agreed server fee and rejects the old one`() {
        val plan = StaticServerCatalogue.plans.single { it.sku == "provm-p1" }
        assertTrue(StorePriceContract.acceptsServerPlan(plan))
        assertFalse(StorePriceContract.acceptsServerPlan(
            plan.copy(serviceFeeUsd = 2.39, usdPrice = 10.34)
        ))
    }

    @Test
    fun `an order must match the quote in cents`() {
        assertTrue(StorePriceContract.matchesOrder(9.54, 9.54))
        assertFalse(StorePriceContract.matchesOrder(9.54, 10.34))
    }
}
