package com.moonvpn.freedom.feature.vpn

import android.content.Context
import com.moonvpn.freedom.data.model.ServerInfo
import com.moonvpn.freedom.data.network.VpnOptimizationService
import com.moonvpn.freedom.data.network.VpnOptimizationLifecycle
import com.moonvpn.freedom.data.network.VpnTransferBudget
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.data.ssh.SshManagementPreparation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive

/** Applies measured, rollback-protected BBR/FQ tuning after the winning VPN path is known. */
internal class AutomaticServerPathTuner(context: Context, private val server: ServerInfo) {
    private val appContext = context.applicationContext
    private val management = SshManagementPreparation()

    suspend fun prepareSessions(progress: suspend (String) -> Unit) {
        val targets = listOfNotNull("Main" to server.mainConnection(),
            server.relayConnectionOrNull()?.let { "Relay" to it })
        for ((label, connection) in targets) {
            progress("Checking $label SSH access before VPN startup…")
            if (!management.prepare(connection)) {
                progress("$label SSH unavailable; VPN tests will continue and server tuning will be skipped.")
            }
        }
    }

    suspend fun tune(
        route: VpnRouteKind,
        selected: AutomaticConfigResult,
        stabilityConfirmed: Boolean,
        progress: suspend (String) -> Unit
    ): List<String> {
        val main = server.mainConnection()
        val relay = server.relayConnectionOrNull()
        val exit = when (route) {
            VpnRouteKind.DIRECT -> main
            VpnRouteKind.RELAY -> relay
            VpnRouteKind.UNKNOWN -> null
        } ?: return listOf("Server BBR/FQ was skipped because the VPN exit could not be identified safely.")
        val targets = if (route == VpnRouteKind.RELAY && relay != null) {
            listOf("Relay (phone ↔ relay)" to relay, "Main (relay ↔ main)" to main)
        } else listOf("Main (phone ↔ server)" to main)
        val clientStable = stabilityConfirmed
        return targets.map { (label, target) ->
            if (!management.isReady(target)) {
                return@map "$label: server tuning skipped because SSH access could not be prepared. Check the saved SSH details."
            }
            progress(if (clientStable) "Safe BBR/FQ measurement: $label"
                else "Unstable path recovery: $label (up to $MAX_ISOLATED_TRIALS isolated trials)")
            var stage = "server tuning initialization"
            val isolatedLifecycle = VpnOptimizationLifecycle(
                beforeServerChange = {
                    stage = "VPN disconnect and direct-network recovery"
                    progress("Disconnecting VPN before changing server networking…")
                    try {
                        InternalVpnController.stop(appContext)
                        InternalVpnController.awaitIdle(timeoutMs = 20_000)
                        DirectNetworkAwaiter.await(appContext)
                        progress("Direct network restored; starting the SSH-only server stage…")
                    } catch (error: Exception) {
                        throw IllegalStateException(
                            "VPN disconnect/direct-network stage failed: ${safeStageReason(error)}", error)
                    }
                },
                afterServerChange = {
                    stage = "VPN reconnect and readiness check"
                    progress("Server setting applied; reconnecting the same VPN path for a clean test…")
                    try {
                        VpnReconnectCoordinator.reconnect(
                            appContext,
                            selected.candidate,
                            progress
                        )
                    } catch (error: Exception) {
                        throw IllegalStateException(
                            "VPN reconnect/ready stage failed: ${safeStageReason(error)}", error)
                    }
                }
            )
            try {
                val messages = mutableListOf<String>()
                val isolatedService = VpnOptimizationService(appContext, exit,
                    VpnTransferBudget.LOW_DATA, isolatedLifecycle)
                var isolated = !clientStable
                var index = 0
                while (index < if (isolated) MAX_ISOLATED_TRIALS else 1) {
                    if (isolated) {
                        stage = "isolated server trial ${index + 1}"
                        progress("$label isolated server trial ${index + 1}/$MAX_ISOLATED_TRIALS: measure, disconnect, change, reconnect, verify…")
                    } else {
                        stage = "initial server trial"
                    }
                    val trialStage = stage
                    val result = isolatedService.optimize(target, rounds = 5) { detail ->
                        stage = "$trialStage / $detail"
                        progress("$label: $detail")
                    }
                    messages += if (isolated) {
                        "Isolated trial ${index + 1}: ${result.message}"
                    } else {
                        "Initial trial: ${result.message}"
                    }
                    if (!isolated &&
                        ServerTuningEscalationPolicy.baselineContradictsClientStability(result)) {
                        // The larger baseline takes precedence over client screening.
                        isolated = true
                        index = 0
                        progress("$label baseline contradicted the earlier stability check; switching to isolated server trials…")
                        continue
                    }
                    if (result.decision == com.moonvpn.freedom.data.network.OptimizationDecision.KEEP ||
                        result.tuning == null && result.decision !=
                        com.moonvpn.freedom.data.network.OptimizationDecision.INCONCLUSIVE) {
                        break
                    }
                    index++
                }
                "$label: ${messages.joinToString("\n")}"
            } catch (cancelled: CancellationException) {
                if (!currentCoroutineContext().isActive) throw cancelled
                "$label: $stage timed out: ${safeStageReason(cancelled)}"
            } catch (error: Exception) {
                "$label: $stage failed: ${safeStageReason(error)}"
            }
        }
    }

    private fun ServerInfo.mainConnection() = ServerConnectionInfo(
        host = ip, port = sshPort, username = sshUsername, password = sshPassword,
        domain = domain, email = sslEmail, panelUsername = panelUsername,
        panelPassword = panelPassword, directDomain = directDomain, hasRelay = hasRelay
    )

    private fun ServerInfo.relayConnectionOrNull(): ServerConnectionInfo? =
        if (relayIp.isBlank() || relayUsername.isBlank() || relayPassword.isBlank()) null else
            ServerConnectionInfo(relayIp, relayPort, relayUsername, relayPassword,
                domain = domain, email = sslEmail, panelUsername = panelUsername,
                panelPassword = panelPassword)

    private fun safeStageReason(error: Throwable): String =
        generateSequence(error) { it.cause }.mapNotNull { it.message?.trim() }
            .firstOrNull { it.isNotBlank() }?.replace(Regex("[\\r\\n\\t]"), " ")
            ?.take(160) ?: error::class.java.simpleName

    private companion object {
        const val MAX_ISOLATED_TRIALS = 3
    }

}
