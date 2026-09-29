package com.moonvpn.freedom.feature.vpn

import android.content.Context
import com.moonvpn.freedom.data.network.BenchmarkSample
import com.moonvpn.freedom.data.network.NetworkBenchmark
import com.moonvpn.freedom.data.network.NetworkBenchmarkResult
import com.moonvpn.freedom.data.network.VpnHttpTransport
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.net.InetAddress
import kotlin.math.sqrt

/** Full HTTPS evidence through the MoonGate TUN, independent of panel installation code. */
internal class InternalVpnBenchmarkRunner(context: Context, expectedExitIps: Set<String>) {
    private val transport = VpnHttpTransport(context)
    private val probe = AdaptiveVpnTransferProbe(transport)
    private val acceptedIps = expectedExitIps.mapNotNull(::normalize).toSet()
    private var traceIdentity: Pair<String?, String?>? = null
    var observedExitIp: String? = null
        private set

    suspend fun run(rounds: Int = 3): NetworkBenchmarkResult = run(
        if (rounds <= 2) VpnBenchmarkPlan.SCREEN else VpnBenchmarkPlan.CONFIRM.copy(rounds = rounds)
    )

    suspend fun run(plan: VpnBenchmarkPlan): NetworkBenchmarkResult {
        checkRoute()
        probe.latency()
        val samples = buildList {
            repeat(plan.rounds.coerceIn(1, 5)) {
                currentCoroutineContext().ensureActive()
                val latencies = buildList {
                    repeat(plan.latencyAttemptsPerRound.coerceIn(3, 9)) {
                        try {
                            add(probe.latency())
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            // A missed sample is recorded as loss instead of invalidating the whole trial.
                        }
                    }
                }
                check(latencies.size >= 2) { "The VPN path was too unstable for a valid sample." }
                val average = latencies.average()
                val jitter = sqrt(latencies.map { (it - average) * (it - average) }.average())
                val loss = 100.0 * (plan.latencyAttemptsPerRound - latencies.size) /
                    plan.latencyAttemptsPerRound
                add(BenchmarkSample(average, jitter, loss,
                    probe.download(plan.downloadBytes), probe.upload(plan.uploadBytes)))
                checkRoute()
            }
        }
        return NetworkBenchmark().calculate(samples)
    }

    private fun checkRoute() {
        val trace = transport.trace()
        val ip = normalize(trace["ip"])
        check(ip != null) { "The VPN exit address could not be verified." }
        if (acceptedIps.isNotEmpty()) {
            check(ip in acceptedIps) {
                "The tested configuration does not exit through the selected server."
            }
        }
        val observed = ip to trace["colo"]
        check(traceIdentity == null || traceIdentity == observed) {
            "The VPN route changed during measurement."
        }
        traceIdentity = observed
        observedExitIp = ip
    }

    private fun normalize(value: String?): String? = value?.takeIf(String::isNotBlank)?.let {
        runCatching { InetAddress.getByName(it).hostAddress }.getOrNull()
    }
}
