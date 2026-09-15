package com.moonvpn.freedom.feature.terminal

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.moonvpn.freedom.data.repository.ServerRepository
import com.moonvpn.freedom.navigation.Routes
import com.moonvpn.freedom.ui.components.WizardBackButton
import kotlinx.coroutines.launch

@Composable
fun ServerTerminalScreen(navController: NavController) {
    val server = ServerRepository.getServer()
    if (server == null) {
        Column(Modifier.fillMaxSize().padding(24.dp)) {
            WizardBackButton(onBack = { navController.navigate(Routes.SavedServers) })
            Text("Select a saved server first.")
        }
        return
    }

    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val service = remember { ServerTerminalService() }
    var command by remember(server.id) { mutableStateOf("uptime\nfree -h\ndf -h\nsystemctl --no-pager --failed") }
    var asRoot by remember(server.id) { mutableStateOf(true) }
    var running by remember(server.id) { mutableStateOf(false) }
    var output by remember(server.id) {
        mutableStateOf(
            "MoonGate terminal connected to ${server.ip}\n" +
                "Write or paste commands above, then send them to the server."
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        WizardBackButton(onBack = { navController.popBackStack() })
        Text("Server terminal", style = MaterialTheme.typography.headlineSmall)
        Text("${server.name.ifBlank { server.domain.ifBlank { server.ip } }}  •  ${server.sshUsername}@${server.ip}:${server.sshPort}")

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Quick commands", style = MaterialTheme.typography.titleMedium)
                QUICK_COMMANDS.forEach { item ->
                    OutlinedButton(
                        onClick = { command = item.command },
                        enabled = !running,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(item.title)
                    }
                }
            }
        }

        OutlinedTextField(
            value = command,
            onValueChange = { command = it },
            label = { Text("Command editor") },
            supportingText = { Text("Paste one command or a small script. It will run as one SSH task.") },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None),
            minLines = 6,
            maxLines = 14,
            enabled = !running,
            modifier = Modifier.fillMaxWidth()
        )

        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(
                checked = asRoot,
                onCheckedChange = { asRoot = it },
                enabled = !running
            )
            Text("Run with root privileges when needed")
        }

        Button(
            onClick = {
                running = true
                output = "Sending command to ${server.ip}..."
                scope.launch {
                    val result = service.run(server, command, asRoot)
                    output = result.output
                    running = false
                }
            },
            enabled = !running && command.isNotBlank(),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (running) "Running..." else "Send command")
        }

        OutlinedButton(
            onClick = { clipboard.setText(AnnotatedString(output)) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Copy terminal output")
        }

        SelectionContainer {
            Text(
                text = output,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 260.dp)
                    .background(Color(0xFF111318))
                    .padding(14.dp),
                color = Color(0xFFE9EEF7),
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

private data class QuickCommand(
    val title: String,
    val command: String
)

private val QUICK_COMMANDS = listOf(
    QuickCommand("Health", "uptime\nfree -h\ndf -h\nsystemctl --no-pager --failed"),
    QuickCommand("Ports", "ss -lntup"),
    QuickCommand("Docker", "docker ps -a --format 'table {{.Names}}\\t{{.Status}}\\t{{.Ports}}'"),
    QuickCommand("Nginx", "nginx -t && systemctl --no-pager status nginx"),
    QuickCommand("Logs", "journalctl -xe --no-pager -n 120")
)
