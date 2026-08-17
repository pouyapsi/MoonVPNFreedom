package com.moonvpn.freedom.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StaticServerCatalogueTest {
    @Test
    fun `fallback catalogue is non empty and uses unique skus`() {
        val plans = StaticServerCatalogue.plans

        assertTrue(plans.isNotEmpty())
        assertEquals(plans.size, plans.map { it.sku }.distinct().size)
    }

    @Test
    fun `sale price includes the thirty percent margin`() {
        val p1 = StaticServerCatalogue.plans.single { it.sku == "provm-p1" }

        assertEquals(7.95, p1.providerUsdPrice, 0.001)
        assertEquals(2.39, p1.serviceFeeUsd, 0.001)
        assertEquals(10.34, p1.usdPrice, 0.001)
    }
}
