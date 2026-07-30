package com.moonvpn.freedom.data.network

data class TcpOptimizationStatus(
    val bbrAvailable: Boolean,
    val bbrEnabled: Boolean,
    val fqAvailable: Boolean,
    val fqEnabled: Boolean,
    val currentCongestionControl: String?,
    val currentQdisc: String?,
    val kernel: String,
    val architecture: String
)