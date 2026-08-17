package com.moonvpn.freedom.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.moonvpn.freedom.data.model.ServerInfo
import com.moonvpn.freedom.data.repository.ServerRepository
import com.moonvpn.freedom.feature.setup.ServerSetupInput
import com.moonvpn.freedom.feature.setup.ServerSetupValidator
import com.moonvpn.freedom.navigation.Routes
import com.moonvpn.freedom.ui.components.WizardBackButton

@Composable
fun ServerSetupScreen(navController: NavController) {
    val savedServer = remember { ServerRepository.getServer() }
    var serverName by remember { mutableStateOf(savedServer?.name.orEmpty()) }
    var serverIp by remember { mutableStateOf(savedServer?.ip.orEmpty()) }
    var domain by remember { mutableStateOf(savedServer?.domain.orEmpty()) }
    var sslEmail by remember { mutableStateOf(savedServer?.sslEmail.orEmpty()) }
    var sshUsername by remember { mutableStateOf(savedServer?.sshUsername.orEmpty()) }
    var sshPassword by remember { mutableStateOf(savedServer?.sshPassword.orEmpty()) }
    var sshPort by remember { mutableStateOf(savedServer?.sshPort?.toString().orEmpty()) }
    var panelUsername by remember { mutableStateOf(savedServer?.panelUsername.orEmpty()) }
    var panelPassword by remember { mutableStateOf(savedServer?.panelPassword.orEmpty()) }
    var relayEnabled by remember { mutableStateOf(savedServer?.hasRelay ?: false) }
    var relayIp by remember { mutableStateOf(savedServer?.relayIp.orEmpty()) }
    var relayUsername by remember { mutableStateOf(savedServer?.relayUsername.orEmpty()) }
    var relayPassword by remember { mutableStateOf(savedServer?.relayPassword.orEmpty()) }
    var relayPort by remember { mutableStateOf(savedServer?.relayPort?.toString().orEmpty()) }
    var errors by remember { mutableStateOf(emptyList<String>()) }
    var savedNotice by remember { mutableStateOf(false) }

    fun input() = ServerSetupInput(
        serverIp, domain, sslEmail, sshUsername, sshPassword, sshPort,
        panelUsername, panelPassword, relayEnabled, relayIp, relayUsername,
        relayPassword, relayPort
    )

    fun saveCurrentServer(validatePanelFields: Boolean): Boolean {
        val validation = if (validatePanelFields) {
            ServerSetupValidator.errors(input())
        } else {
            ServerSetupValidator.serverOnlyErrors(input())
        }
        errors = validation
        if (validation.isNotEmpty()) return false
        val base = savedServer ?: ServerInfo()
        ServerRepository.saveServer(
            base.copy(
                name = serverName.trim(),
                ip = serverIp.trim(),
                domain = domain.trim().lowercase(),
                sslEmail = sslEmail.trim(),
                sshUsername = sshUsername.trim(),
                sshPassword = sshPassword,
                sshPort = sshPort.toInt(),
                panelUsername = panelUsername.trim(),
                panelPassword = panelPassword,
                hasRelay = relayEnabled,
                relayIp = if (relayEnabled) relayIp.trim() else "",
                relayUsername = if (relayEnabled) relayUsername.trim() else "",
                relayPassword = if (relayEnabled) relayPassword else "",
                relayPort = if (relayEnabled) relayPort.toInt() else 22
            )
        )
        savedNotice = true
        return true
    }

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
        Text("Server and panel administrator", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Examples are hints only and are never submitted. Enter your own details. " +
                "Saved credentials are encrypted on this device."
        )

        SetupField(serverName, { serverName = it }, "Server name (optional)", "Example: Germany Production")
        SetupField(serverIp, { serverIp = it }, "Server IP / Host", "Example: 203.0.113.10")
        SetupField(domain, { domain = it }, "Panel domain", "Example: panel.example.com")
        SetupField(sslEmail, { sslEmail = it }, "Email for SSL", "Example: admin@example.com", email = true)
        SetupField(sshUsername, { sshUsername = it }, "SSH username", "Example: root")
        SetupField(
            sshPassword,
            { sshPassword = it },
            "SSH password",
            "Example: StrongSshPassword!",
            password = true
        )
        SetupField(
            sshPort,
            { sshPort = it.filter(Char::isDigit) },
            "SSH port",
            "Example: 22",
            numeric = true
        )

        Text(
            "Panel login account",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 8.dp)
        )
        SetupField(panelUsername, { panelUsername = it }, "Panel username", "Example: paneladmin")
        SetupField(
            panelPassword,
            { panelPassword = it },
            "Panel password (12+)",
            "Example: StrongPanelPassword!",
            password = true
        )

        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Checkbox(checked = relayEnabled, onCheckedChange = { relayEnabled = it })
            Text("Use a Relay server")
        }

        if (relayEnabled) {
            Text("Relay details", style = MaterialTheme.typography.titleMedium)
            SetupField(relayIp, { relayIp = it }, "Relay IP / Host", "Example: 198.51.100.20")
            SetupField(relayUsername, { relayUsername = it }, "Relay SSH username", "Example: root")
            SetupField(
                relayPassword,
                { relayPassword = it },
                "Relay SSH password",
                "Example: StrongRelayPassword!",
                password = true
            )
            SetupField(
                relayPort,
                { relayPort = it.filter(Char::isDigit) },
                "Relay SSH port",
                "Example: 22",
                numeric = true
            )
        }

        errors.forEach { Text(it, color = MaterialTheme.colorScheme.error) }
        if (savedNotice) {
            Text(
                "Server information was encrypted and saved on this device.",
                color = MaterialTheme.colorScheme.primary
            )
        }

        OutlinedButton(
            onClick = {
                if (!saveCurrentServer(validatePanelFields = false)) return@OutlinedButton
                ServerRepository.saveCurrentToList(displayName = serverName)
                navController.navigate(Routes.SavedServers) {
                    popUpTo(Routes.SavedServers) { inclusive = true }
                    launchSingleTop = true
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Save to list without panel installation") }

        Button(
            onClick = {
                if (!saveCurrentServer(validatePanelFields = true)) return@Button
                navController.navigate(Routes.ConnectionCheck)
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Save and check connection") }
    }
}

@Composable
private fun SetupField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    example: String,
    password: Boolean = false,
    numeric: Boolean = false,
    email: Boolean = false
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = { Text(example) },
        singleLine = true,
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(
            keyboardType = when {
                password -> KeyboardType.Password
                numeric -> KeyboardType.Number
                email -> KeyboardType.Email
                else -> KeyboardType.Text
            }
        ),
        modifier = Modifier.fillMaxWidth()
    )
}
