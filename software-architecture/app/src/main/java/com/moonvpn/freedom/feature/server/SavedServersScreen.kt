package com.moonvpn.freedom.feature.server

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.moonvpn.freedom.data.repository.ServerRepository
import com.moonvpn.freedom.navigation.Routes
import com.moonvpn.freedom.feature.nodes.PanelNodeManagerRegistry
import com.moonvpn.freedom.ui.components.WizardBackButton

@Composable
fun SavedServersScreen(navController: NavController) {
    val uriHandler = LocalUriHandler.current
    var servers by remember { mutableStateOf(ServerRepository.listServers()) }
    var pendingDeleteId by remember { mutableStateOf<String?>(null) }
    val current = ServerRepository.getServer()
    val currentIsUnsaved = current != null && servers.none { it.id == current.id || it.ip == current.ip }

    val pendingDelete = servers.firstOrNull { it.id == pendingDeleteId }
    if (pendingDelete != null) {
        AlertDialog(
            onDismissRequest = { pendingDeleteId = null },
            title = { Text("Remove server") },
            text = {
                Text(
                    "Remove \"${pendingDelete.name.ifBlank { pendingDelete.ip }}\" from the app? " +
                        "Nothing will be deleted from the VPS itself."
                )
            },
            confirmButton = {
                Button(onClick = {
                    ServerRepository.removeServer(pendingDelete.id)
                    servers = ServerRepository.listServers()
                    pendingDeleteId = null
                }) { Text("Remove") }
            },
            dismissButton = {
                OutlinedButton(onClick = { pendingDeleteId = null }) { Text("Cancel") }
            }
        )
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        WizardBackButton(navController::popBackStack)
        Text("Saved servers", style = MaterialTheme.typography.headlineSmall)
        Text("Only servers currently saved on this device are shown here.")

        if (currentIsUnsaved) {
            Button(
                onClick = {
                    ServerRepository.saveCurrentToList()
                    servers = ServerRepository.listServers()
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Save current server") }
        }
        OutlinedButton(
            onClick = {
                ServerRepository.beginNewServer()
                navController.navigate(Routes.ServerSetup)
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Add a new server") }

        if (servers.isEmpty()) {
            Text("No server has been saved yet.")
        }

        servers.forEach { server ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        server.name.ifBlank { server.domain.ifBlank { server.ip } },
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(server.ip)
                    Text("Panel: ${server.panelName.ifBlank { "Not installed" }}")
                    if (server.panelUrl.isNotBlank()) {
                        Text(
                            text = server.panelUrl,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable { uriHandler.openUri(server.panelUrl) }
                        )
                    }
                    if (server.domain.isNotBlank()) Text("Domain: ${server.domain}")
                    Button(
                        onClick = {
                            ServerRepository.selectServer(server.id)
                            navController.navigate(Routes.ConfigurationCheck)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Check and repair configurations") }
                    if (PanelNodeManagerRegistry.forPanel(server.panelName) != null) {
                        OutlinedButton(
                            onClick = {
                                ServerRepository.selectServer(server.id)
                                navController.navigate(Routes.PanelNodes)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Manage panel nodes") }
                    }
                    OutlinedButton(
                        onClick = {
                            ServerRepository.selectServer(server.id)
                            navController.navigate(Routes.SwapManagement)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Manage Swap memory") }
                    OutlinedButton(
                        onClick = {
                            ServerRepository.selectServer(server.id)
                            navController.navigate(Routes.Relay)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Configure Relay for this server") }
                    OutlinedButton(
                        onClick = { pendingDeleteId = server.id },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Remove from server list", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}
