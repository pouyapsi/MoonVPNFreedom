package com.moonvpn.freedom.data.network

import android.content.Context
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.localization.localText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import java.net.InetAddress
import kotlin.math.sqrt

internal class VpnBenchmarkRunner(
    context: Context,
    private val exitServer: ServerConnectionInfo,
    private val budget: VpnTransferBudget = VpnTransferBudget.STANDARD
) {
    private val transport = VpnHttpTransport(context)
    private val probe = VpnTransferProbe(transport)
    private var identities: Set<String>? = null
    private var traceIdentity: Pair<String?, String?>? = null

    fun resetConnectionIdentity() {
        transport.resetNetworkSelection()
        traceIdentity = null
    }

    private suspend fun checkRoute() {
        transport.requireVpn()
        if (identities == null) {
            // Route validation remains independent of the SSH control channel.
            identities = setOfNotNull(runCatching {
                InetAddress.getByName(exitServer.host).hostAddress
            }.getOrNull())
        }
        val trace = VpnProbeRetry.once { withContext(Dispatchers.IO) { transport.trace() } }
        val ip = trace["ip"]?.takeIf { it.matches(Regex("[0-9a-fA-F:.]+")) }
            ?.let { InetAddress.getByName(it).hostAddress }
        check(ip != null && ip in identities.orEmpty()) {
            localText("خروجی VPN متعلق به سرور انتخاب‌شده نیست. همان ساب/کانفیگ را متصل کنید.",
                "VPN traffic does not exit through the selected server. Connect its subscription/configuration.")
        }
        val observed = ip to trace["colo"]
        check(traceIdentity == null || traceIdentity == observed) {
            localText("مسیر یا مقصد آزمون عوض شد؛ مقایسه متوقف شد.", "The exit or test location changed; comparison stopped.")
        }
        traceIdentity = observed
    }

    suspend fun run(@Suppress("UNUSED_PARAMETER") server: ServerConnectionInfo, rounds: Int): NetworkBenchmarkResult {
        checkRoute()
        VpnProbeRetry.once { probe.latency() } // Warm-up is not included in evidence.
        val samples = buildList {
            repeat(rounds.coerceIn(3, 5)) {
                currentCoroutineContext().ensureActive()
                val latency = buildList {
                    repeat(5) {
                        try {
                            add(VpnProbeRetry.once { probe.latency() })
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            if (!VpnProbeRetry.isRecoverable(error)) throw error
                        }
                    }
                }
                check(latency.size >= 2) {
                    "VPN baseline latency had fewer than two valid samples."
                }
                val average = latency.average()
                val jitter = sqrt(latency.map { (it - average) * (it - average) }.average())
                val down = VpnProbeRetry.once { probe.download(budget.downloadBytes) }
                val up = VpnProbeRetry.once { probe.upload(budget.uploadBytes) }
                checkRoute()
                add(BenchmarkSample(average, jitter,
                    100.0 * (5 - latency.size) / 5, down, up))
            }
        }
        return NetworkBenchmark().calculate(samples)
    }
}
