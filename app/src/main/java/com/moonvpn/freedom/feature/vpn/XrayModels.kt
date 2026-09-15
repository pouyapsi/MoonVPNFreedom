package com.moonvpn.freedom.feature.vpn

import com.moonvpn.freedom.data.network.NetworkBenchmarkResult

data class XrayCandidate(
    val id: String,
    val label: String,
    val xrayJson: String,
    val outboundTag: String,
    val tuning: VpnTuningProfile = VpnTuningProfile.original(),
    val convertedShare: Boolean = false,
    /** Resolved before Android enters the VPN, then served by Xray's intercepted DNS. */
    val benchmarkHostIps: List<String> = emptyList()
)

data class LatencyEvidence(
    val candidate: XrayCandidate,
    val successfulRuns: Int,
    val medianDelayMs: Double?,
    val jitterMs: Double?,
    val observedExitIp: String? = null
)

data class AutomaticConfigResult(
    val candidate: XrayCandidate,
    val latencyEvidence: LatencyEvidence,
    val benchmark: NetworkBenchmarkResult?,
    val error: String? = null,
    val score: Double? = null,
    val observedExitIp: String? = latencyEvidence.observedExitIp
)

data class AutomaticConfigReport(
    val results: List<AutomaticConfigResult>,
    val selected: AutomaticConfigResult?,
    val tuningResults: List<AutomaticConfigResult> = emptyList(),
    val route: VpnRouteKind = VpnRouteKind.UNKNOWN,
    val serverTuningNotes: List<String> = emptyList()
)
