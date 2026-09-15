package com.moonvpn.freedom.data.network

data class NetworkBenchmarkResult(
    val samples: List<BenchmarkSample>,
    val averageLatencyMs: Double?,
    val averageJitterMs: Double?,
    val averagePacketLossPercent: Double?,
    val averageDownloadKbps: Double?,
    val averageUploadKbps: Double?,
    val score: Double
)
