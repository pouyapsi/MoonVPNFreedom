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
import com.moonvpn.freedom.localization.localText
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
            working = true; message = null; details = null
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
        if (server != null) runOperation { service.status(server) }
    }

    if (confirmRemoval && server != null) {
        AlertDialog(
            onDismissRequest = { confirmRemoval = false },
            title = { Text(localText("حذف Swap برنامه", "Remove MoonGate Swap", "Удалить Swap MoonGate", "删除 MoonGate 交换空间")) },
            text = { Text(localText(
                "فقط فایل Swap ساخته‌شده توسط برنامه حذف می‌شود و Swap سرویس‌دهنده دست‌نخورده می‌ماند.",
                "Only the Swap file managed by MoonGate is removed. Provider Swap remains unchanged.",
                "Удаляется только Swap MoonGate; Swap провайдера не изменяется.",
                "仅删除 MoonGate 管理的交换文件，服务商交换空间不会更改。"
            )) },
            confirmButton = { Button(onClick = { confirmRemoval = false; runOperation { service.removeManaged(server) } }) { Text("Remove") } },
            dismissButton = { OutlinedButton(onClick = { confirmRemoval = false }) { Text("Cancel") } }
        )
    }

    Column(
        Modifier.fillMaxSize().imePadding().navigationBarsPadding()
            .verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        WizardBackButton(navController::popBackStack)
        Text(localText("افزودن حافظه Swap", "Swap memory", "Память Swap", "交换内存"),
            style = MaterialTheme.typography.headlineSmall)
        Text(server?.let { "${it.name.ifBlank { it.ip }} (${it.ip})" } ?: "No server selected")
        Text(localText(
            "برای سرورهای کم‌رم، بین ۱ تا ۱۶ گیگابایت Swap امن اضافه کنید.",
            "Add 1 to 16 GB of managed disk-backed memory for low-RAM servers.",
            "Добавьте 1–16 ГБ управляемой Swap-памяти.",
            "为低内存服务器添加 1 到 16 GB 的托管交换空间。"
        ))
        status?.let {
            Text("Total Swap: ${formatBytes(it.totalBytes)}")
            Text("Free Swap: ${formatBytes(it.freeBytes)}")
            Text("MoonGate Swap: ${if (it.managedActive) formatBytes(it.managedBytes) else "Not active"}")
            Text("Swappiness: ${it.swappiness}${if (it.swappiness == 10) " (optimized)" else ""}")
        }
        OutlinedTextField(
            value = sizeGb,
            onValueChange = { sizeGb = it.filter(Char::isDigit).take(2) },
            label = { Text("Additional Swap size (GB)") },
            placeholder = { Text("Example: 2") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            enabled = !working && status?.managedActive != true,
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = {
                val error = SwapSizeValidator.error(sizeGb)
                if (error != null) message = error else if (server != null) runOperation { service.add(server, sizeGb.toInt()) }
            },
            enabled = !working && server != null && status?.managedActive != true,
            modifier = Modifier.fillMaxWidth()
        ) { if (working) CircularProgressIndicator(strokeWidth = 2.dp) else Text("Add and verify Swap") }
        OutlinedButton(
            onClick = { if (server != null) runOperation { service.status(server) } },
            enabled = !working && server != null,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Refresh status") }
        if ((status?.totalBytes ?: 0L) > 0L && status?.swappiness != 10) {
            OutlinedButton(
                onClick = { if (server != null) runOperation { service.optimizeSwappiness(server) } },
                enabled = !working && server != null,
                modifier = Modifier.fillMaxWidth()
            ) { Text("Apply optimized swappiness (10)") }
        }
        if (status?.managedActive == true) {
            OutlinedButton(onClick = { confirmRemoval = true }, enabled = !working,
                modifier = Modifier.fillMaxWidth()) {
                Text("Remove MoonGate Swap", color = MaterialTheme.colorScheme.error)
            }
        }
        message?.let { Text(it, color = if (it.contains("fail", true) || it.contains("must", true)) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) }
        details?.let { Text(it.takeLast(4_000), style = MaterialTheme.typography.bodySmall) }
    }
}

internal fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024 * 1024 -> "%.2f GB".format(bytes / (1024.0 * 1024 * 1024))
    bytes >= 1024L * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024))
    else -> "$bytes bytes"
}
