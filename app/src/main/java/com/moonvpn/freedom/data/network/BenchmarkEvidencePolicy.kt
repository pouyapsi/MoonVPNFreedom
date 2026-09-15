package com.moonvpn.freedom.data.network

import kotlin.math.abs

internal object BenchmarkEvidencePolicy {
    fun reliable(result: NetworkBenchmarkResult): Boolean {
        if (result.samples.size < 3) return false
        val down = result.samples.mapNotNull { it.downloadKbps }
        val up = result.samples.mapNotNull { it.uploadKbps }
        return down.size == result.samples.size && up.size == result.samples.size &&
            stable(down) && stable(up)
    }

    private fun stable(values: List<Double>): Boolean {
        if (values.any { !it.isFinite() || it <= 0 }) return false
        val median = values.sorted()[values.size / 2]
        // A varying mobile route must not be presented as proof of tuning success.
        return values.count { abs(it - median) > median * 0.35 } <= values.size / 5
    }

    fun materiallyRegressed(before: NetworkBenchmarkResult, after: NetworkBenchmarkResult): Boolean {
        fun slower(old: Double?, new: Double?) = old != null && new != null && new < old * 0.8
        val lossBefore = before.averagePacketLossPercent
        val lossAfter = after.averagePacketLossPercent
        return slower(before.averageDownloadKbps, after.averageDownloadKbps) ||
            slower(before.averageUploadKbps, after.averageUploadKbps) ||
            (lossBefore != null && lossAfter != null && lossAfter > lossBefore + 3)
    }
}
