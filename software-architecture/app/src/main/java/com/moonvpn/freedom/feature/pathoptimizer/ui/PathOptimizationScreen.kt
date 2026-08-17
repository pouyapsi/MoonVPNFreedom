package com.moonvpn.freedom.feature.pathoptimizer.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.moonvpn.freedom.data.repository.ServerRepository
import com.moonvpn.freedom.feature.pathoptimizer.engine.SmartPathOptimizationEngine
import com.moonvpn.freedom.feature.pathoptimizer.model.OptimizationReport
import com.moonvpn.freedom.feature.pathoptimizer.model.ProbeStats
import com.moonvpn.freedom.feature.pathoptimizer.model.RouteKind
import com.moonvpn.freedom.ui.components.WizardBackButton
import java.util.Locale

@Composable
fun PathOptimizationScreen(navController: NavController) {
    val engine = remember { SmartPathOptimizationEngine() }
    var runKey by remember { mutableIntStateOf(0) }
    var running by remember { mutableStateOf(true) }
    var report by remember { mutableStateOf<OptimizationReport?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val events = remember { mutableStateListOf<String>() }

    LaunchedEffect(runKey) {
        val server = ServerRepository.getServer()
        if (server == null) {
            running = false
            error = "No server is selected."
            return@LaunchedEffect
        }
        running = true
        report = null
        error = null
        events.clear()
        runCatching {
            engine.optimize(server) { event -> events += event.message }
        }.onSuccess {
            report = it
        }.onFailure {
            error = it.message ?: "Path optimization failed."
        }
        running = false
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        WizardBackButton(navController::popBackStack)
        Text(
            "Smart path analysis and optimization",
            style = MaterialTheme.typography.headlineSmall
        )
        Text(
            "The app measures and snapshots first. Changes are kept only after validation."
        )

        if (running) CircularProgressIndicator()
        events.forEach { message -> Text("• $message") }

        error?.let { message ->
            Card(Modifier.fillMaxWidth()) {
                Text(
                    text = message,
                    modifier = Modifier.padding(16.dp),
                    color = MaterialTheme.colorScheme.error
                )
            }
        }

        report?.let { value -> ReportCard(value) }

        if (!running) {
            Button(
                onClick = { runKey += 1 },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Run analysis again") }
        }
        OutlinedButton(
            onClick = navController::popBackStack,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Back") }
    }
}

@Composable
private fun ReportCard(report: OptimizationReport) {
    Card(Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                if (report.accepted) {
                    "Result validated; changes were kept."
                } else {
                    "No improvement; changes were rolled back."
                },
                style = MaterialTheme.typography.titleMedium
            )
            Text("Before: ${format(report.baseline.preferredStats)}")
            Text("After: ${format(report.finalMeasurement.preferredStats)}")
            Text(
                "Preferred path: " + when (report.finalMeasurement.preferred) {
                    RouteKind.DIRECT -> "Direct"
                    RouteKind.RELAY -> "Relay"
                }
            )
            report.kernelReceipts.forEach { receipt ->
                Text(
                    "${receipt.role}: BBR=${receipt.bbrEnabled}, fq=${receipt.fqEnabled}, " +
                        "keys=${receipt.appliedKeys.size}"
                )
            }
            report.panelReceipt?.let { receipt ->
                Text("${receipt.panelName}: ${receipt.message}")
            }
            report.notes.forEach { Text("• $it") }
        }
    }
}

private fun format(stats: ProbeStats): String {
    if (!stats.reachable) return "unreachable"
    return String.format(
        Locale.US,
        "median %.1f ms, jitter %.1f ms, loss %.1f%%, score %.1f",
        stats.medianMs ?: 0.0,
        stats.jitterMs ?: 0.0,
        stats.lossPercent,
        stats.score
    )
}
