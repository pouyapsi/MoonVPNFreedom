package com.moonvpn.freedom.data.network

class VpnOptimizationLifecycle(
    val beforeServerChange: suspend () -> Unit,
    val afterServerChange: suspend () -> Unit
)
