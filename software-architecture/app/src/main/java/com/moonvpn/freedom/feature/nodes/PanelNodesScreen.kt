package com.moonvpn.freedom.feature.nodes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.moonvpn.freedom.data.repository.ServerRepository
import com.moonvpn.freedom.ui.components.WizardBackButton
import kotlinx.coroutines.launch

@Composable
fun PanelNodesScreen(navController: NavController) {
    val server = remember { ServerRepository.getServer() }
    val manager = remember(server?.panelName) {
        PanelNodeManagerRegistry.forPanel(server?.panelName.orEmpty())
    }
    var nodeName by remember { mutableStateOf("") }
    var nodeAddress by remember { mutableStateOf("") }
    var sshUsername by remember { mutableStateOf("") }
    var sshPassword by remember { mutableStateOf("") }
    var sshPort by remember { mutableStateOf("") }
    var servicePort by remember { mutableStateOf("") }
    var apiPort by remember { mutableStateOf("") }
    var coreConfigId by remember { mutableStateOf("") }
    var errors by remember { mutableStateOf(emptyList<String>()) }
    var result by remember { mutableStateOf<String?>(null) }
    var details by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }
    var savedNodes by remember { mutableStateOf(server?.panelNodes.orEmpty()) }
    val scope = rememberCoroutineScope()

    fun input() = NodeSetupInput(
        name = nodeName,
        address = nodeAddress,
        sshUsername = sshUsername,
        sshPassword = sshPassword,
        sshPort = sshPort,
        servicePort = servicePort,
        apiPort = apiPort,
        coreConfigId = coreConfigId
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        WizardBackButton(navController::popBackStack)
        Text("Panel nodes", style = MaterialTheme.typography.headlineSmall)
        Text("Selected panel: ${server?.panelName?.ifBlank { "Unknown" } ?: "No server selected"}")

        savedNodes.forEach { node ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(node.name, style = MaterialTheme.typography.titleMedium)
                    Text("${node.address}:${node.servicePort}")
                    Text("API port: ${node.apiPort} | Core: ${node.coreConfigId}")
                    Text("Status: ${node.status}")
                }
            }
        }

        if (manager == null) {
            Text(
                "Node automation for this panel will be enabled after its server test. PasarGuard is available first.",
                color = MaterialTheme.colorScheme.error
            )
            return@Column
        }

        Text("Add a panel Node", style = MaterialTheme.typography.titleLarge)
        Text(
            "The app installs the panel's official Node on the remote server, opens only its required ports, " +
                "registers it through the panel API and verifies synchronization."
        )
        NodeField(nodeName, { nodeName = it }, "Node name", "Example: Germany Node 1")
        NodeField(nodeAddress, { nodeAddress = it.trim() }, "Node IP / Host", "Example: 203.0.113.20")
        NodeField(sshUsername, { sshUsername = it }, "Node SSH username", "Example: root")
        NodeField(
            sshPassword,
            { sshPassword = it },
            "Node SSH password",
            "Example: StrongNodePassword!",
            password = true
        )
        NodeField(
            sshPort,
            { sshPort = it.filter(Char::isDigit) },
            "Node SSH port",
            "Example: 22",
            numeric = true
        )
        NodeField(
            servicePort,
            { servicePort = it.filter(Char::isDigit) },
            "Node service port",
            "Example: 62050",
            numeric = true
        )
        NodeField(
            apiPort,
            { apiPort = it.filter(Char::isDigit) },
            "Node API port",
            "Example: 62051",
            numeric = true
        )
        NodeField(
            coreConfigId,
            { coreConfigId = it.filter(Char::isDigit) },
            "Core configuration ID",
            "Example: 1",
            numeric = true
        )

        errors.forEach { Text(it, color = MaterialTheme.colorScheme.error) }
        result?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        details?.takeIf(String::isNotBlank)?.let { Text(it, style = MaterialTheme.typography.bodySmall) }

        Button(
            onClick = {
                val value = input()
                errors = NodeSetupValidator.errors(value)
                if (errors.isNotEmpty() || server == null) return@Button
                scope.launch {
                    working = true
                    result = null
                    details = null
                    val operation = runCatching { manager.addNode(server, value) }
                        .getOrElse {
                            PanelNodeResult(false, it.message ?: "Node setup failed.")
                        }
                    if (operation.success && operation.node != null) {
                        ServerRepository.addPanelNode(operation.node)
                        savedNodes = ServerRepository.getServer()?.panelNodes.orEmpty()
                        sshPassword = ""
                        result = operation.message
                    } else {
                        errors = listOf(operation.message)
                    }
                    details = operation.details
                    working = false
                }
            },
            enabled = !working && server != null,
            modifier = Modifier.fillMaxWidth()
        ) {
            if (working) CircularProgressIndicator(strokeWidth = 2.dp)
            else Text("Install and register Node")
        }
    }
}

@Composable
private fun NodeField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    example: String,
    password: Boolean = false,
    numeric: Boolean = false
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = { Text(example) },
        singleLine = true,
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (numeric) KeyboardType.Number else if (password) KeyboardType.Password else KeyboardType.Text
        ),
        modifier = Modifier.fillMaxWidth()
    )
}
