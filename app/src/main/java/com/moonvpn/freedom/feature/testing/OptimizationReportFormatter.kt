package com.moonvpn.freedom.feature.testing

import com.moonvpn.freedom.data.network.NetworkBenchmarkResult
import com.moonvpn.freedom.data.network.OptimizationWorkflowResult
import com.moonvpn.freedom.localization.localText
import java.util.Locale

internal fun formatOptimizationReport(label: String, report: OptimizationWorkflowResult): String = buildString {
    appendLine("$label:")
    appendLine(report.message)
    appendLine(localText("آزمون HTTPS از داخل VPN به Cloudflare؛ تأخیر، زمان پاسخ HTTPS است نه پینگ ICMP.",
        "HTTPS through VPN to Cloudflare; delay is HTTPS response time, not ICMP ping."))
    fun values(title: String, result: NetworkBenchmarkResult) {
        fun number(value: Double?, divisor: Double = 1.0) = value?.let { String.format(Locale.US, "%.2f", it / divisor) } ?: "—"
        appendLine("$title: ↓ ${number(result.averageDownloadKbps, 1000.0)} Mbps | ↑ ${number(result.averageUploadKbps, 1000.0)} Mbps")
        appendLine(localText("تأخیر", "Delay") + ": ${number(result.averageLatencyMs)} ms | " +
            localText("نوسان", "Jitter") + ": ${number(result.averageJitterMs)} ms")
    }
    values(localText("قبل", "Before"), report.beforeBenchmark)
    report.afterBenchmark?.takeIf { report.tuning != null }?.let { values(localText("بعد", "After"), it) }
    append(localText("نتیجه", "Decision")).append(": ").append(report.decision)
}
