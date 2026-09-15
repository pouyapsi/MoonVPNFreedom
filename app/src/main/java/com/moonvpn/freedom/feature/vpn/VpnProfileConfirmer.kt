package com.moonvpn.freedom.feature.vpn

import android.content.Context
import com.moonvpn.freedom.data.network.VpnProbeRetry
import kotlinx.coroutines.CancellationException

internal data class ConnectedVpnSelection(
    val result: AutomaticConfigResult,
    val note: String? = null,
    val stabilityConfirmed: Boolean = false
)

/** Confirms a screened profile and deliberately leaves the selected VPN running. */
internal class VpnProfileConfirmer(
    context: Context,
    private val expectedExitIps: Set<String>
) {
    private val appContext = context.applicationContext

    suspend fun confirm(
        ranked: List<AutomaticConfigResult>,
        progress: suspend (String) -> Unit
    ): ConnectedVpnSelection {
        val candidates = ranked.filter { it.benchmark != null }.take(2)
        val failures = mutableListOf<Pair<AutomaticConfigResult, Throwable>>()
        val unstable = mutableListOf<AutomaticConfigResult>()
        for ((index, result) in candidates.withIndex()) {
            val screenStable = VpnPathStabilityPolicy.isStable(result.benchmark)
            val attempts = if (screenStable) STABLE_CONFIRM_ATTEMPTS else 1
            for (attempt in 0 until attempts) {
                var keepConnected = false
                try {
                    progress("Confirmation ${index + 1}.${attempt + 1}/$attempts: ${result.candidate.tuning.title}")
                    val session = InternalVpnController.start(appContext, result.candidate)
                    InternalVpnController.awaitConnected(session)
                    VpnNetworkAwaiter.await(appContext)
                    val runner = InternalVpnBenchmarkRunner(appContext, expectedExitIps)
                    val benchmark = runner.run(VpnBenchmarkPlan.CONFIRM)
                    val measured = result.copy(benchmark = benchmark,
                        observedExitIp = runner.observedExitIp)
                    // Both samples must meet the stability threshold.
                    if (!screenStable || !VpnPathStabilityPolicy.isStable(benchmark)) {
                        unstable += measured
                        continue
                    }
                    keepConnected = true
                    return ConnectedVpnSelection(measured, stabilityConfirmed = true)
                } catch (error: Throwable) {
                    if (error is CancellationException) throw error
                    val recoverable = VpnProbeRetry.isRecoverable(error)
                    if (attempt == attempts - 1 || !recoverable) {
                        failures += result to error
                    }
                    if (!recoverable) break
                } finally {
                    if (!keepConnected) disconnect()
                }
            }
        }

        unstable.firstOrNull()?.let { fallback ->
            progress("No client profile was consistently stable; reconnecting the best measured path before isolated server trials…")
            val session = InternalVpnController.start(appContext, fallback.candidate)
            InternalVpnController.awaitConnected(session)
            VpnNetworkAwaiter.await(appContext)
            return ConnectedVpnSelection(fallback,
                "Client MTU/MUX trials could not make the route consistently stable; isolated server trials were enabled.",
                stabilityConfirmed = false)
        }

        val fallback = candidates.firstOrNull()
        if (fallback != null && failures.isNotEmpty() &&
            failures.all { VpnProbeRetry.isRecoverable(it.second) }) {
            progress("Transfer confirmation was interrupted; keeping the best verified profile connected…")
            val session = InternalVpnController.start(appContext, fallback.candidate)
            InternalVpnController.awaitConnected(session)
            VpnNetworkAwaiter.await(appContext)
            return ConnectedVpnSelection(fallback,
                "Repeated confirmation met a transient mobile socket closure; the profile that passed real VPN screening remains connected and isolated server trials were enabled.",
                stabilityConfirmed = false)
        }
        val details = failures.map { (result, error) ->
            "${result.candidate.tuning.title}: ${safeReason(error)}"
        }.distinct().take(2).joinToString(" | ")
        error(if (details.isBlank()) "No tuned profile passed confirmation."
            else "Confirmation failed: $details")
    }

    private suspend fun disconnect() {
        InternalVpnController.stop(appContext)
        runCatching { InternalVpnController.awaitIdle() }
    }

    private fun safeReason(error: Throwable): String {
        val reason = generateSequence(error) { it.cause }
            .mapNotNull { it.message?.trim()?.takeIf(String::isNotBlank) }.lastOrNull()
            ?: error::class.java.simpleName
        return reason.replace(Regex("[\\r\\n\\t]"), " ").take(120)
    }

    private companion object {
        const val STABLE_CONFIRM_ATTEMPTS = 2
    }
}
