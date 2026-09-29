package com.moonvpn.freedom.data.remote

import kotlin.math.roundToInt

internal object StorePriceContract {
    fun acceptsServerPlan(plan: ServerPlan): Boolean {
        val baseCents = (plan.providerUsdPrice * 100).roundToInt()
        val feeCents = (plan.serviceFeeUsd * 100).roundToInt()
        val totalCents = (plan.usdPrice * 100).roundToInt()
        if (baseCents <= 0 || feeCents < 0 || totalCents <= 0) return false
        val expectedTotal = (baseCents * 120 + 99) / 100
        return totalCents == expectedTotal && feeCents == expectedTotal - baseCents
    }

    fun matchesOrder(quotedUsd: Double, orderedUsd: Double): Boolean =
        (quotedUsd * 100).roundToInt() == (orderedUsd * 100).roundToInt()
}
