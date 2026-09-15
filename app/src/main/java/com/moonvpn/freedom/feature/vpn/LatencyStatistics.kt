package com.moonvpn.freedom.feature.vpn

import kotlin.math.abs

object LatencyStatistics {
    fun median(values: List<Double>): Double? {
        if (values.isEmpty()) return null
        val sorted = values.sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[middle]
        else (sorted[middle - 1] + sorted[middle]) / 2.0
    }

    fun robustJitter(values: List<Double>): Double? {
        val center = median(values) ?: return null
        return median(values.map { abs(it - center) })?.times(1.4826)
    }
}
