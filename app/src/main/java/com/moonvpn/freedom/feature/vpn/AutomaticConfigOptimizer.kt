package com.moonvpn.freedom.feature.vpn

import android.content.Context
import com.moonvpn.freedom.data.license.LicenseRepository
import com.moonvpn.freedom.data.model.ServerInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.InetAddress

/** Selects an inbound method, tunes the winner, and optionally performs measured server tuning. */
class AutomaticConfigOptimizer(context: Context, private val server: ServerInfo? = null) {
    private val appContext = context.applicationContext
    private val expectedIps = server?.let {
        setOf(it.ip, it.relayIp).filter(String::isNotBlank).toSet()
    }.orEmpty()

    suspend fun run(
        candidates: List<XrayCandidate>,
        mode: VpnOptimizationMode = VpnOptimizationMode.CLIENT_AND_SERVER,
        preferredCandidateId: String? = null,
        preferredTuningId: String? = null,
        progress: suspend (String) -> Unit = {}
    ): AutomaticConfigReport = withContext(Dispatchers.IO) {
        check(LicenseRepository.isPlus()) { "Plus is required for automatic configuration optimization." }
        require(candidates.isNotEmpty()) { "No usable configurations were imported." }
        require(!mode.changesServer || server != null) {
            "Server details are required only when server optimization is requested."
        }
        InternalVpnController.stop(appContext)
        runCatching { InternalVpnController.awaitIdle() }
        val serverTuner = if (mode.changesServer) {
            AutomaticServerPathTuner(appContext, requireNotNull(server))
        } else null
        serverTuner?.prepareSessions(progress)
        val benchmarkIps = InetAddress.getAllByName("speed.cloudflare.com")
            .filterIsInstance<Inet4Address>().mapNotNull(InetAddress::getHostAddress).distinct()
        check(benchmarkIps.isNotEmpty()) {
            "The benchmark host could not be resolved before starting the VPN."
        }
        val preparedCandidates = candidates.map { it.copy(benchmarkHostIps = benchmarkIps) }

        progress("Ordering inbound methods, then verifying them through the real VPN…")
        val latency = XrayAutoLatencyTester(expectedIps, appContext.cacheDir)
            .test(preparedCandidates, rounds = 3)
        // Ping orders candidates; the TUN benchmark determines availability.
        val orderedFinalists = (server?.let {
            XrayTuningPlanner.methodFinalists(latency, it, limit = latency.size)
        } ?: latency.distinctBy {
            runCatching { XrayTransportInspector.inspect(it.candidate).signature }
                .getOrDefault(it.candidate.id)
        }).prioritize { it.candidate.id == preferredCandidateId }
        val methodFinalists = server?.let {
            VpnRouteTrialPlanner.coverAvailableRoutes(orderedFinalists, it, METHOD_TRIAL_LIMIT)
        } ?: orderedFinalists.take(METHOD_TRIAL_LIMIT)
        check(methodFinalists.isNotEmpty()) { "No inbound method was available for the VPN benchmark." }

        val methodResults = benchmarkCandidates(methodFinalists, VpnBenchmarkPlan.SCREEN,
            "Inbound method", progress, maxSuccessful = METHOD_TRIAL_LIMIT)
        val rankedMethods = AutomaticConfigRanker.rank(methodResults)
        val methodWinner = (server?.let { XrayTuningPlanner.preferDirect(rankedMethods, it) }
            ?: rankedMethods.firstOrNull { it.benchmark != null })
            ?: error(benchmarkFailure(methodResults))

        val descriptor = XrayTransportInspector.inspect(methodWinner.candidate)
        progress("Tuning ${descriptor.signature}: MTU, MUX and keep-alive…")
        val variants = PanelClientTuningPolicy.tuningVariants(server, methodWinner.candidate)
            .prioritize { it.tuning.id == preferredTuningId }
        val variantEvidence = variants.map { variant ->
            methodWinner.latencyEvidence.copy(candidate = variant)
        }
        val tuningResults = AutomaticConfigRanker.rank(
            benchmarkCandidates(variantEvidence, VpnBenchmarkPlan.SCREEN,
                "Client profile", progress)
        )
        check(tuningResults.any { it.benchmark != null }) {
            "No client tuning profile completed the VPN benchmark."
        }

        progress("Confirming and keeping the best profile connected…")
        val confirmation = VpnProfileConfirmer(appContext, expectedIps)
            .confirm(tuningResults, progress)
        val confirmed = confirmation.result

        val route = server?.let {
            XrayTransportInspector.route(confirmed.candidate, it, confirmed.observedExitIp)
        } ?: VpnRouteKind.UNKNOWN
        if (serverTuner != null) {
            progress("VPN connected. Applying measured server optimization…")
        } else {
            progress("VPN connected. Server settings were not changed.")
        }
        val serverNotes = buildList {
            if (serverTuner != null) {
                confirmation.note?.let(::add)
                addAll(serverTuner.tune(route, confirmed, confirmation.stabilityConfirmed, progress))
            }
        }
        AutomaticConfigReport(
            results = rankedMethods,
            selected = confirmed,
            tuningResults = tuningResults,
            route = route,
            serverTuningNotes = serverNotes
        )
    }

    private suspend fun benchmarkCandidates(
        evidence: List<LatencyEvidence>,
        plan: VpnBenchmarkPlan,
        stage: String,
        progress: suspend (String) -> Unit,
        maxSuccessful: Int? = null
    ): List<AutomaticConfigResult> {
        val measured = mutableListOf<AutomaticConfigResult>()
        for ((index, item) in evidence.withIndex()) {
            progress("$stage ${index + 1}/${evidence.size}: ${item.candidate.label} — ${item.candidate.tuning.title}")
            try {
                val session = InternalVpnController.start(appContext, item.candidate)
                InternalVpnController.awaitConnected(session)
                VpnNetworkAwaiter.await(appContext)
                val runner = InternalVpnBenchmarkRunner(appContext, expectedIps)
                val benchmark = runner.run(plan)
                measured += AutomaticConfigResult(item.candidate, item, benchmark,
                    observedExitIp = runner.observedExitIp)
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                measured += AutomaticConfigResult(item.candidate, item, null,
                    error.message?.take(200) ?: "Full VPN test failed.")
            } finally {
                InternalVpnController.stop(appContext)
                runCatching { InternalVpnController.awaitIdle() }
            }
            if (maxSuccessful != null && measured.count { it.benchmark != null } >= maxSuccessful) {
                break
            }
        }
        return measured
    }

    private fun benchmarkFailure(results: List<AutomaticConfigResult>): String {
        val causes = results.mapNotNull { it.error?.trim()?.takeIf(String::isNotEmpty) }
            .distinct().take(3)
        return if (causes.isEmpty()) "No inbound method completed the VPN benchmark."
        else "VPN benchmark failed: ${causes.joinToString(" | ")}"
    }

    private fun <T> List<T>.prioritize(preferred: (T) -> Boolean): List<T> {
        val (remembered, remaining) = partition(preferred)
        return remembered + remaining
    }

    private companion object {
        const val METHOD_TRIAL_LIMIT = 3
    }

}
