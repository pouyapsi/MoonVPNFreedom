package com.moonvpn.freedom.feature.pathoptimizer.model

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max

enum class RouteKind {
    DIRECT,
    RELAY
}

enum class OptimizationStage {
    DISCOVERY,
    BASELINE_TEST,
    SNAPSHOT,
    KERNEL_TUNING,
    PANEL_TUNING,
    VALIDATION_TEST,
    ROLLBACK,
    FINISHED
}

data class OptimizationEvent(
    val stage: OptimizationStage,
    val message: String
)

data class ProbeTarget(
    val label: String,
    val host: String,
    val port: Int,
    val protocol: String = "tcp"
) {
    init {
        require(host.isNotBlank()) { "Probe target host cannot be blank." }
        require(port in 1..65535) { "Probe target port is invalid." }
    }
}

data class ProbeStats(
    val attempts: Int,
    val successes: Int,
    val lossPercent: Double,
    val medianMs: Double?,
    val p95Ms: Double?,
    val jitterMs: Double?,
    val score: Double
) {
    val reachable: Boolean
        get() = successes > 0

    companion object {
        fun fromSamples(samples: List<Long?>): ProbeStats {
            if (samples.isEmpty()) {
                return ProbeStats(
                    attempts = 0,
                    successes = 0,
                    lossPercent = 100.0,
                    medianMs = null,
                    p95Ms = null,
                    jitterMs = null,
                    score = Double.POSITIVE_INFINITY
                )
            }

            val values = samples.filterNotNull().map(Long::toDouble).sorted()
            val loss = ((samples.size - values.size).toDouble() / samples.size.toDouble()) * 100.0
            if (values.isEmpty()) {
                return ProbeStats(
                    attempts = samples.size,
                    successes = 0,
                    lossPercent = 100.0,
                    medianMs = null,
                    p95Ms = null,
                    jitterMs = null,
                    score = Double.POSITIVE_INFINITY
                )
            }

            val median = percentile(values, 0.50)
            val p95 = percentile(values, 0.95)
            val jitter = if (values.size < 2) {
                0.0
            } else {
                values.zipWithNext { left, right -> abs(right - left) }.average()
            }

            // Packet loss is weighted heavily because a low ping with unstable
            // delivery is not useful on filtered or high-jitter networks.
            val score = median + (jitter * 2.0) + (loss * 12.0) + max(0.0, p95 - median) * 0.35
            return ProbeStats(
                attempts = samples.size,
                successes = values.size,
                lossPercent = loss,
                medianMs = median,
                p95Ms = p95,
                jitterMs = jitter,
                score = score
            )
        }

        fun combine(first: ProbeStats, second: ProbeStats): ProbeStats {
            if (!first.reachable || !second.reachable) {
                return ProbeStats(
                    attempts = max(first.attempts, second.attempts),
                    successes = 0,
                    lossPercent = 100.0,
                    medianMs = null,
                    p95Ms = null,
                    jitterMs = null,
                    score = Double.POSITIVE_INFINITY
                )
            }
            val combinedLoss = 100.0 * (
                1.0 -
                    (1.0 - first.lossPercent / 100.0) *
                    (1.0 - second.lossPercent / 100.0)
                )
            val median = requireNotNull(first.medianMs) + requireNotNull(second.medianMs)
            val p95 = requireNotNull(first.p95Ms) + requireNotNull(second.p95Ms)
            val jitter = requireNotNull(first.jitterMs) + requireNotNull(second.jitterMs)
            val score = median + jitter * 2.0 + combinedLoss * 12.0 + max(0.0, p95 - median) * 0.35
            return ProbeStats(
                attempts = max(first.attempts, second.attempts),
                successes = minOf(first.successes, second.successes),
                lossPercent = combinedLoss,
                medianMs = median,
                p95Ms = p95,
                jitterMs = jitter,
                score = score
            )
        }

        private fun percentile(values: List<Double>, fraction: Double): Double {
            if (values.size == 1) return values.first()
            val index = ceil((values.size - 1) * fraction).toInt().coerceIn(values.indices)
            return values[index]
        }
    }
}

data class RouteMeasurement(
    val direct: ProbeStats,
    val deviceToRelay: ProbeStats? = null,
    val relayToMain: ProbeStats? = null,
    val relayCombined: ProbeStats? = null,
    val preferred: RouteKind
) {
    val preferredStats: ProbeStats
        get() = when (preferred) {
            RouteKind.DIRECT -> direct
            RouteKind.RELAY -> relayCombined ?: direct
        }

    companion object {
        fun choose(
            direct: ProbeStats,
            deviceToRelay: ProbeStats?,
            relayToMain: ProbeStats?
        ): RouteMeasurement {
            val relay = if (deviceToRelay != null && relayToMain != null) {
                ProbeStats.combine(deviceToRelay, relayToMain)
            } else {
                null
            }
            val preferred = if (relay != null && relay.reachable && relay.score < direct.score) {
                RouteKind.RELAY
            } else {
                RouteKind.DIRECT
            }
            return RouteMeasurement(
                direct = direct,
                deviceToRelay = deviceToRelay,
                relayToMain = relayToMain,
                relayCombined = relay,
                preferred = preferred
            )
        }
    }
}

data class KernelTuningReceipt(
    val role: String,
    val snapshotDirectory: String,
    val appliedKeys: List<String>,
    val bbrEnabled: Boolean,
    val fqEnabled: Boolean
)

data class PanelTuningReceipt(
    val panelName: String,
    val backupDirectory: String?,
    val changedItems: Int,
    val message: String
)

data class OptimizationReport(
    val runId: String,
    val baseline: RouteMeasurement,
    val finalMeasurement: RouteMeasurement,
    val accepted: Boolean,
    val rolledBack: Boolean,
    val kernelReceipts: List<KernelTuningReceipt>,
    val panelReceipt: PanelTuningReceipt?,
    val notes: List<String>
)
