package com.moonvpn.freedom.data.network

import kotlin.math.abs
import kotlin.math.max

/** A score change alone is not evidence of faster transfers or lower delay. */
internal object MeasuredGainPolicy {
    fun decide(before: NetworkBenchmarkResult, after: NetworkBenchmarkResult): OptimizationDecision {
        if (!BenchmarkEvidencePolicy.reliable(before) || !BenchmarkEvidencePolicy.reliable(after)) {
            return OptimizationDecision.INCONCLUSIVE
        }
        val bd = median(before.samples.mapNotNull { it.downloadKbps })
        val ad = median(after.samples.mapNotNull { it.downloadKbps })
        val bu = median(before.samples.mapNotNull { it.uploadKbps })
        val au = median(after.samples.mapNotNull { it.uploadKbps })
        val bl = median(before.samples.mapNotNull { it.latencyMs })
        val al = median(after.samples.mapNotNull { it.latencyMs })
        if (BenchmarkEvidencePolicy.materiallyRegressed(before, after) ||
            worsened(bl, al, 15.0, 0.15) || decreased(bd, ad) || decreased(bu, au)) {
            return OptimizationDecision.ROLLBACK
        }
        val download = improved(before, after, { it.downloadKbps }, lowerIsBetter = false)
        val upload = improved(before, after, { it.uploadKbps }, lowerIsBetter = false)
        val latency = improved(before, after, { it.latencyMs }, lowerIsBetter = true)
        return if (download || upload || latency) OptimizationDecision.KEEP else OptimizationDecision.INCONCLUSIVE
    }

    private fun improved(before: NetworkBenchmarkResult, after: NetworkBenchmarkResult,
                         value: (BenchmarkSample) -> Double?, lowerIsBetter: Boolean): Boolean {
        val a = before.samples.mapNotNull(value)
        val b = after.samples.mapNotNull(value)
        if (a.size != before.samples.size || b.size != after.samples.size ||
            (a + b).any { !it.isFinite() || it <= 0 }) return false
        val old = median(a)!!
        val new = median(b)!!
        val noise = max(mad(a, old), mad(b, new)) * 3
        val threshold = max(max(old * 0.10, if (lowerIsBetter) 10.0 else 100.0), noise)
        val gain = if (lowerIsBetter) old - new else new - old
        val supporting = b.count { if (lowerIsBetter) it < old else it > old }
        return gain >= threshold && supporting * 5 >= b.size * 4
    }

    internal fun median(values: List<Double>): Double? {
        if (values.isEmpty()) return null
        val sorted = values.sorted()
        return (sorted[(sorted.size - 1) / 2] + sorted[sorted.size / 2]) / 2
    }
    private fun mad(values: List<Double>, center: Double) = median(values.map { abs(it - center) }) ?: 0.0
    private fun decreased(old: Double?, new: Double?) = old != null && new != null && new < old * 0.90
    private fun worsened(old: Double?, new: Double?, floor: Double, fraction: Double) =
        old != null && new != null && new > old + max(floor, old * fraction)
}
