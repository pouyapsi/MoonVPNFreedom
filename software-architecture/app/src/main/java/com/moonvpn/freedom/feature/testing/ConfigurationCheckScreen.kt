package com.moonvpn.freedom.feature.testing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.moonvpn.freedom.data.model.ServerInfo
import com.moonvpn.freedom.data.repository.ServerRepository
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.installer.PanelInstallerRegistry
import com.moonvpn.freedom.installer.PanelType
import com.moonvpn.freedom.navigation.Routes
import com.moonvpn.freedom.ui.components.WizardBackButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun ConfigurationCheckScreen(navController: NavController) {
    val scope = rememberCoroutineScope()
    val server = ServerRepository.getServer()
    var running by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        WizardBackButton(navController::popBackStack)
        Text("Configuration check", style = MaterialTheme.typography.headlineSmall)

        if (server == null) {
            Text("Select a saved server or enter server information.")
            Button(
                onClick = { navController.navigate(Routes.SavedServers) },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Choose from saved servers") }
            Button(
                onClick = { navController.navigate(Routes.ServerSetup) },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Add a server without installing a panel") }
            return@Column
        }

        Text(
            "${server.name.ifBlank { server.ip }} — " +
                server.panelName.ifBlank { "Server only" }
        )
        Text(
            "Smart optimization measures direct and Relay paths, saves a snapshot, " +
                "applies controlled kernel tuning and keeps changes only after validation."
        )
        Button(
            onClick = { navController.navigate(Routes.PathOptimization) },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Run smart path analysis and optimization") }

        if (server.panelName.isBlank()) {
            Text(
                "No panel is linked to this saved server. Server-level path and kernel " +
                    "optimization are still available."
            )
            return@Column
        }

        Text(
            "With your permission, the app verifies the panel service and its generated " +
                "configuration. Recoverable panel issues can be repaired by the adapter."
        )
        if (running) CircularProgressIndicator()
        Button(
            enabled = !running,
            onClick = {
                running = true
                result = null
                scope.launch {
                    try {
                        val panel = runCatching {
                            PanelType.valueOf(server.panelName)
                        }.getOrNull()
                        val adapter = panel?.let(PanelInstallerRegistry::adapterFor)
                        result = if (adapter == null) {
                            "The saved panel type is not recognized."
                        } else {
                            val checked = adapter.verify(server.toConnectionInfo())
                            buildString {
                                append(checked.message)
                                checked.details.takeIf(String::isNotBlank)?.let {
                                    append("\n").append(it)
                                }
                            }
                        }
                    } catch (error: Throwable) {
                        if (error is CancellationException) throw error
                        result = error.message ?: "Configuration check failed."
                    } finally {
                        running = false
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Allow panel check and repair") }

        result?.let {
            val failed = it.contains("failed", ignoreCase = true) ||
                it.contains("error", ignoreCase = true)
            Text(
                it,
                color = if (failed) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.primary
                }
            )
        }
    }
}

private fun ServerInfo.toConnectionInfo() = ServerConnectionInfo(
    host = ip,
    port = sshPort,
    username = sshUsername,
    password = sshPassword,
    domain = domain,
    email = sslEmail,
    panelUsername = panelUsername,
    panelPassword = panelPassword
)

