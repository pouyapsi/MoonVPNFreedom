package com.moonvpn.freedom.feature.pathoptimizer.engine

import com.moonvpn.freedom.data.model.ServerInfo
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.feature.pathoptimizer.model.KernelTuningReceipt
import com.moonvpn.freedom.feature.pathoptimizer.model.OptimizationEvent
import com.moonvpn.freedom.feature.pathoptimizer.model.OptimizationReport
import com.moonvpn.freedom.feature.pathoptimizer.model.OptimizationStage
import com.moonvpn.freedom.feature.pathoptimizer.model.PanelTuningReceipt
import com.moonvpn.freedom.feature.pathoptimizer.model.ProbeTarget
import com.moonvpn.freedom.feature.pathoptimizer.model.RouteMeasurement
import com.moonvpn.freedom.feature.pathoptimizer.model.mainConnection
import com.moonvpn.freedom.feature.pathoptimizer.model.relayConnectionOrNull
import com.moonvpn.freedom.feature.pathoptimizer.panel.PanelPathOptimizer
import com.moonvpn.freedom.feature.pathoptimizer.panel.PanelPathOptimizerRegistry
import com.moonvpn.freedom.feature.pathoptimizer.probe.LocalTcpPathProbe
import com.moonvpn.freedom.feature.pathoptimizer.probe.RemoteTcpPathProbe
import com.moonvpn.freedom.feature.pathoptimizer.probe.ServiceEndpointDiscovery
import com.moonvpn.freedom.feature.pathoptimizer.tuning.KernelTuningManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.delay

class SmartPathOptimizationEngine(
    private val localProbe: LocalTcpPathProbe = LocalTcpPathProbe(),
    private val remoteProbe: RemoteTcpPathProbe = RemoteTcpPathProbe(),
    private val discovery: ServiceEndpointDiscovery = ServiceEndpointDiscovery(),
    private val kernel: KernelTuningManager = KernelTuningManager()
) {
    suspend fun optimize(
        serverInfo: ServerInfo,
        onProgress: (OptimizationEvent) -> Unit = {}
    ): OptimizationReport {
        validate(serverInfo)
        val runId = newRunId()
        val main = serverInfo.mainConnection()
        val relay = serverInfo.relayConnectionOrNull()
        val notes = mutableListOf<String>()
        val kernelReceipts = mutableListOf<Pair<ServerConnectionInfo, KernelTuningReceipt>>()
        var panelReceipt: PanelTuningReceipt? = null
        val panelOptimizer = PanelPathOptimizerRegistry.forPanel(serverInfo.panelName)

        onProgress(event(OptimizationStage.DISCOVERY, "Discovering live service ports…"))
        val mainTargets = discovery.discover(serverInfo, main)
        if (mainTargets.all { it.port == main.port }) {
            notes += "No panel provisioning file was found; path testing used the SSH endpoint."
        } else {
            notes += "Path tests used ${mainTargets.size} live TCP inbound endpoint(s)."
        }

        onProgress(event(OptimizationStage.BASELINE_TEST, "Measuring routes before changes…"))
        val baseline = measure(serverInfo, mainTargets, relay)

        try {
            onProgress(event(OptimizationStage.SNAPSHOT, "Saving a snapshot of current server settings…"))
            val includeUdp = serverInfo.installedInbounds.any(::looksUdpBased)

            onProgress(event(OptimizationStage.KERNEL_TUNING, "Applying controlled tuning to the main server…"))
            val mainReceipt = kernel.apply(
                server = main,
                runId = runId,
                role = "main",
                includeUdpBuffers = includeUdp
            )
            kernelReceipts += main to mainReceipt

            if (relay != null) {
                onProgress(event(OptimizationStage.KERNEL_TUNING, "Applying controlled tuning to Relay…"))
                val relayReceipt = kernel.apply(
                    server = relay,
                    runId = runId,
                    role = "relay",
                    includeUdpBuffers = includeUdp
                )
                kernelReceipts += relay to relayReceipt
            }

            onProgress(event(OptimizationStage.PANEL_TUNING, "Checking and optimizing the panel core…"))
            panelReceipt = panelOptimizer.apply(
                serverInfo = serverInfo,
                server = main,
                runId = runId,
                bbrAvailable = mainReceipt.bbrEnabled
            )

            delay(2_000)
            onProgress(event(OptimizationStage.VALIDATION_TEST, "Measuring again and comparing results…"))
            val after = measure(serverInfo, mainTargets, relay)
            val accepted = shouldKeep(baseline, after)

            if (!accepted) {
                onProgress(event(OptimizationStage.ROLLBACK, "No improvement detected; rolling back automatically…"))
                rollbackAll(
                    serverInfo = serverInfo,
                    main = main,
                    panelOptimizer = panelOptimizer,
                    panelReceipt = panelReceipt,
                    kernelReceipts = kernelReceipts
                )
                delay(1_000)
                val restored = measure(serverInfo, mainTargets, relay)
                notes += "All managed changes were rolled back because validation did not improve stability."
                onProgress(event(OptimizationStage.FINISHED, "Unsuitable tuning was rolled back."))
                return OptimizationReport(
                    runId = runId,
                    baseline = baseline,
                    finalMeasurement = restored,
                    accepted = false,
                    rolledBack = true,
                    kernelReceipts = kernelReceipts.map { it.second },
                    panelReceipt = panelReceipt,
                    notes = notes
                )
            }

            notes += "Managed changes were kept because the post-change route passed the acceptance policy."
            onProgress(event(OptimizationStage.FINISHED, "Optimization completed and passed validation."))
            return OptimizationReport(
                runId = runId,
                baseline = baseline,
                finalMeasurement = after,
                accepted = true,
                rolledBack = false,
                kernelReceipts = kernelReceipts.map { it.second },
                panelReceipt = panelReceipt,
                notes = notes
            )
        } catch (error: Throwable) {
            onProgress(event(OptimizationStage.ROLLBACK, "An error occurred; rolling back managed changes…"))
            runCatching {
                rollbackAll(
                    serverInfo = serverInfo,
                    main = main,
                    panelOptimizer = panelOptimizer,
                    panelReceipt = panelReceipt,
                    kernelReceipts = kernelReceipts
                )
            }.onFailure { rollbackError ->
                notes += "Rollback warning: ${rollbackError.message.orEmpty()}"
            }
            throw IllegalStateException(
                error.message ?: "Smart path optimization failed and managed changes were rolled back.",
                error
            )
        }
    }

    private suspend fun measure(
        serverInfo: ServerInfo,
        mainTargets: List<ProbeTarget>,
        relay: ServerConnectionInfo?
    ): RouteMeasurement {
        val direct = localProbe.probe(mainTargets)
        if (relay == null) return RouteMeasurement.choose(direct, null, null)

        val relayTargets = mainTargets.map { target ->
            target.copy(host = relay.host, label = "Relay ${target.label}")
        }
        var deviceToRelay = localProbe.probe(relayTargets)
        if (!deviceToRelay.reachable) {
            // A Relay implementation can use a different forwarding port.
            // SSH reachability remains a conservative health fallback.
            deviceToRelay = localProbe.probe(
                listOf(
                    ProbeTarget(
                        label = "Relay SSH fallback",
                        host = relay.host,
                        port = relay.port
                    )
                )
            )
        }
        val relayToMain = remoteProbe.probe(relay, mainTargets)
        return RouteMeasurement.choose(direct, deviceToRelay, relayToMain)
    }

    private fun shouldKeep(
        baseline: RouteMeasurement,
        after: RouteMeasurement
    ): Boolean {
        val beforeStats = baseline.preferredStats
        val afterStats = after.preferredStats
        if (!afterStats.reachable) return false
        if (!beforeStats.reachable) return true

        val scoreWithinLimit = afterStats.score <= beforeStats.score * 1.05
        val meaningfulImprovement = afterStats.score <= beforeStats.score * 0.95
        val lossImproved = afterStats.lossPercent + 1.0 < beforeStats.lossPercent
        val noLargeLossRegression = afterStats.lossPercent <= beforeStats.lossPercent + 3.0
        return noLargeLossRegression && (scoreWithinLimit || meaningfulImprovement || lossImproved)
    }

    private suspend fun rollbackAll(
        serverInfo: ServerInfo,
        main: ServerConnectionInfo,
        panelOptimizer: PanelPathOptimizer,
        panelReceipt: PanelTuningReceipt?,
        kernelReceipts: List<Pair<ServerConnectionInfo, KernelTuningReceipt>>
    ) {
        val failures = mutableListOf<String>()
        if (panelReceipt?.backupDirectory != null) {
            runCatching {
                panelOptimizer.rollback(serverInfo, main, panelReceipt)
            }.onFailure {
                failures += "Panel rollback: ${it.message.orEmpty()}"
            }
        }
        kernelReceipts.asReversed().forEach { (server, receipt) ->
            runCatching {
                kernel.rollback(server, receipt)
            }.onFailure {
                failures += "${receipt.role} kernel rollback: ${it.message.orEmpty()}"
            }
        }
        if (failures.isNotEmpty()) {
            throw IllegalStateException(failures.joinToString(separator = "\n"))
        }
    }

    private fun validate(server: ServerInfo) {
        require(server.ip.isNotBlank()) { "Main server IP is missing." }
        require(server.sshUsername.isNotBlank()) { "Main SSH username is missing." }
        require(server.sshPassword.isNotBlank()) { "Main SSH password is missing." }
        require(server.sshPort in 1..65535) { "Main SSH port is invalid." }
        if (server.hasRelay) {
            require(server.relayIp.isNotBlank()) { "Relay IP is missing." }
            require(server.relayUsername.isNotBlank()) { "Relay SSH username is missing." }
            require(server.relayPassword.isNotBlank()) { "Relay SSH password is missing." }
            require(server.relayPort in 1..65535) { "Relay SSH port is invalid." }
        }
    }

    private fun looksUdpBased(value: String): Boolean {
        val normalized = value.lowercase()
        return listOf("wireguard", "hysteria", "tuic", "quic", "kcp")
            .any(normalized::contains)
    }

    private fun event(stage: OptimizationStage, message: String) =
        OptimizationEvent(stage, message)

    private fun newRunId(): String =
        SimpleDateFormat("yyyyMMdd'T'HHmmss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date())
}
