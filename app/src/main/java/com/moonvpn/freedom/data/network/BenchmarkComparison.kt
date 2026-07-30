package com.moonvpn.freedom.data.network

data class BenchmarkComparison(
    val latencyImproved: Boolean,
    val jitterImproved: Boolean,
    val packetLossImproved: Boolean,
    val overallImproved: Boolean
)