package com.moonvpn.freedom.feature.swap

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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.moonvpn.freedom.data.repository.ServerRepository
import com.moonvpn.freedom.ui.components.WizardBackButton
import kotlinx.coroutines.launch

@Composable
fun SwapManagementScreen(navController: NavController) {
    val server = remember { ServerRepository.getServer() }
    val service = remember { SwapManagementService() }
    val scope = rememberCoroutineScope()
    var sizeGb by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<SwapStatus?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var details by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }
    var confirmRemoval by remember { mutableStateOf(false) }

    fun runOperation(block: suspend () -> SwapOperationResult) {
        scope.launch {
            working = true
            message = null
            details = null
            val result = runCatching { block() }.getOrElse {
                SwapOperationResult(false, it.message ?: "Swap operation failed.")
            }
            status = result.status ?: status
            message = result.message
            details = result.details.takeIf(String::isNotBlank)
            working = false
        }
    }

    LaunchedEffect(server?.id, server?.ip) {
        if (server != null) {
            working = true
            val result = runCatching { service.status(server) }.getOrNull()
            status = result?.status
            if (result?.success == false) {
                message = result.message
                details = result.details.takeIf(String::isNotBlank)
            }
            working = false
        }
    }

    if (confirmRemoval && server != null) {
        AlertDialog(
            onDismissRequest = { confirmRemoval = false },
            title = { Text("Remove MoonVPN Swap") },
            text = {
                Text(
                    "Only /swapfile.moonvpn and its exact startup entry will be removed. " +
                        "Other Swap devices and files will remain unchanged."
                )
            },
            confirmButton = {
                Button(onClick = {
                    confirmRemoval = false
                    runOperation { service.removeManaged(server) }
                }) { Text("Remove managed Swap") }
            },
            dismissButton = {
                OutlinedButton(onClick = { confirmRemoval = false }) { Text("Cancel") }
            }
        )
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
        Text("Swap memory", style = MaterialTheme.typography.headlineSmall)
        Text(
            server?.let { "Selected server: ${it.name.ifBlank { it.ip }} (${it.ip})" }
                ?: "No server is selected."
        )
        Text(
            "Add disk-backed memory when RAM is limited. The app manages only its own Swap file " +
                "and never changes Swap supplied by your hosting provider."
        )

        status?.let {
            Text("Total Swap: ${formatBytes(it.totalBytes)}")
            Text("Free Swap: ${formatBytes(it.freeBytes)}")
            Text("MoonVPN Swap: ${if (it.managedActive) formatBytes(it.managedBytes) else "Not active"}")
        }

        OutlinedTextField(
            value = sizeGb,
            onValueChange = { sizeGb = it.filter(Char::isDigit).take(2) },
            label = { Text("Additional Swap size (GB)") },
            placeholder = { Text("Example: 2") },
            supportingText = { Text("Allowed range: 1–16 GB") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            enabled = !working && status?.managedActive != true,
            modifier = Modifier.fillMaxWidth()
        )

        Button(
            onClick = {
                val error = SwapSizeValidator.error(sizeGb)
                if (error != null) {
                    message = error
                } else if (server != null) {
                    runOperation { service.add(server, sizeGb.toInt()) }
                }
            },
            enabled = !working && server != null && status?.managedActive != true,
            modifier = Modifier.fillMaxWidth()
        ) {
            if (working) CircularProgressIndicator(strokeWidth = 2.dp)
            else Text("Add and verify Swap")
        }

        OutlinedButton(
            onClick = {
                if (server != null) runOperation { service.status(server) }
            },
            enabled = !working && server != null,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Refresh status") }

        if (status?.managedActive == true) {
            OutlinedButton(
                onClick = { confirmRemoval = true },
                enabled = !working,
                modifier = Modifier.fillMaxWidth()
            ) { Text("Remove MoonVPN Swap", color = MaterialTheme.colorScheme.error) }
        }

        message?.let {
            Text(it, color = if (it.contains("failed", true) || it.contains("must", true)) {
                MaterialTheme.colorScheme.error
            } else MaterialTheme.colorScheme.primary)
        }
        details?.let { Text(it.takeLast(4_000), style = MaterialTheme.typography.bodySmall) }
    }
}

internal fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024 * 1024 -> "%.2f GB".format(bytes / (1024.0 * 1024 * 1024))
    bytes >= 1024L * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024))
    else -> "$bytes bytes"
}
