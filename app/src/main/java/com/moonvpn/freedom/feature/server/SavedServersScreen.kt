package com.moonvpn.freedom.feature.server

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.moonvpn.freedom.data.repository.ServerRepository
import com.moonvpn.freedom.localization.localText
import com.moonvpn.freedom.navigation.Routes
import com.moonvpn.freedom.ui.components.WizardBackButton
import kotlinx.coroutines.launch

@Composable
fun SavedServersScreen(navController: NavController) {
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val telegramBackupService = remember { ServerBackupTelegramService() }
    val lifecycleOwner = LocalLifecycleOwner.current
    var servers by remember { mutableStateOf(ServerRepository.listServers()) }
    var pendingDeleteId by remember { mutableStateOf<String?>(null) }
    var backupMessage by remember { mutableStateOf<String?>(null) }
    var backupRunningId by remember { mutableStateOf<String?>(null) }
    val current = ServerRepository.getServer()
    var expandedServerId by remember { mutableStateOf(current?.id.orEmpty()) }
    val selectingForConfiguration =
        navController.previousBackStackEntry?.destination?.route == Routes.ConfigurationCheck

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                servers = ServerRepository.listServers()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val pendingDelete = servers.firstOrNull { it.id == pendingDeleteId }
    if (pendingDelete != null) {
        AlertDialog(
            onDismissRequest = { pendingDeleteId = null },
            title = {
                Text(localText("حذف سرور", "Remove server", "Удалить сервер", "删除服务器"))
            },
            text = {
                Text(localText(
                    "آیا مطمئن هستید که می‌خواهید «${pendingDelete.name.ifBlank { pendingDelete.ip }}» را فقط از فهرست برنامه حذف کنید؟ هیچ فایلی از خود VPS پاک نمی‌شود.",
                    "Remove “${pendingDelete.name.ifBlank { pendingDelete.ip }}” from the app list? Nothing will be deleted from the VPS itself.",
                    "Удалить «${pendingDelete.name.ifBlank { pendingDelete.ip }}» только из списка приложения? На VPS ничего не удаляется.",
                    "是否仅从应用列表中删除“${pendingDelete.name.ifBlank { pendingDelete.ip }}”？VPS 本身不会删除任何内容。"
                ))
            },
            confirmButton = {
                Button(onClick = {
                    ServerRepository.removeServer(pendingDelete.id)
                    servers = ServerRepository.listServers()
                    pendingDeleteId = null
                }) {
                    Text(localText("حذف", "Remove", "Удалить", "删除"))
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { pendingDeleteId = null }) {
                    Text(localText("لغو", "Cancel", "Отмена", "取消"))
                }
            }
        )
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        WizardBackButton(navController::popBackStack)
        Text(
            localText("فهرست سرورها", "Saved servers", "Сохранённые серверы", "已保存的服务器"),
            style = MaterialTheme.typography.headlineSmall
        )
        backupMessage?.let { Text(it, color = MaterialTheme.colorScheme.secondary) }
        Button(
            onClick = {
                ServerRepository.beginNewServer()
                navController.navigate(Routes.ServerSetup)
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(localText("افزودن سرور دیگر", "Add another server", "Добавить другой сервер", "添加另一台服务器"))
        }
        if (servers.isEmpty()) {
            Text(localText(
                "هنوز سروری ذخیره نشده است. پس از تحویل پنل، گزینهٔ ذخیره در فهرست را بزنید.",
                "No server has been saved yet. Save it to the list after panel delivery.",
                "Серверы ещё не сохранены. Сохраните сервер после выдачи панели.",
                "尚未保存服务器。面板交付后请将其保存到列表。"
            ))
            if (current != null && current.panelName.isNotBlank()) {
                Button(
                    onClick = {
                        ServerRepository.saveCurrentToList(
                            current.panelName,
                            current.panelUrl,
                            current.installedInbounds,
                            current.name
                        )
                        navController.navigate(Routes.SavedServers) {
                            popUpTo(Routes.SavedServers) { inclusive = true }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(localText("ذخیرهٔ سرور فعلی", "Save current server", "Сохранить текущий сервер", "保存当前服务器")) }
            } else {
                Button(
                    onClick = {
                        ServerRepository.beginNewServer()
                        navController.navigate(Routes.ServerSetup)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(localText("افزودن سرور", "Add server", "Добавить сервер", "添加服务器")) }
            }
        }
        servers.forEach { server ->
            val parentServer = if (server.isRelayServer) {
                servers.firstOrNull { it.id == server.parentServerId }
            } else null
            val linkedRelays = if (server.isRelayServer) emptyList() else {
                servers.filter { it.isRelayServer && it.parentServerId == server.id }
            }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val expanded = expandedServerId == server.id
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                server.name.ifBlank { server.domain.ifBlank { server.ip } },
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                if (server.isRelayServer) "RELAY" else "MAIN",
                                color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                        Text(server.ip, style = MaterialTheme.typography.titleSmall)
                    }
                    if (server.isRelayServer) {
                        parentServer?.let { parent ->
                            Text(localText(
                                "ریلیِ سرور اصلی: ${parent.name.ifBlank { parent.ip }}",
                                "Relay for main server: ${parent.name.ifBlank { parent.ip }}",
                                "Relay основного сервера: ${parent.name.ifBlank { parent.ip }}",
                                "主服务器的中继：${parent.name.ifBlank { parent.ip }}"
                            ))
                            Text("Panel: ${parent.panelName.ifBlank { "Not installed" }}")
                            if (parent.domain.isNotBlank()) Text("Domain: ${parent.domain}")
                        }
                    } else {
                        Text("Panel: ${server.panelName.ifBlank { "Not installed" }}")
                    }
                    if (server.panelUrl.isNotBlank()) {
                        Text(
                            text = server.panelUrl,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable {
                                uriHandler.openUri(server.panelUrl)
                            }
                        )
                    }
                    if (!server.isRelayServer && server.domain.isNotBlank()) {
                        Text("Domain: ${server.domain}")
                    }
                    val directDomain = parentServer?.directDomain ?: server.directDomain
                    if (directDomain.isNotBlank()) {
                        Text("Direct domain: $directDomain")
                    }
                    if (selectingForConfiguration) {
                        Button(
                            onClick = {
                                ServerRepository.selectServer(server.id)
                                navController.popBackStack()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                localText(
                                    "انتخاب برای بررسی و بهینه‌سازی",
                                    "Select for check and optimization",
                                    "Выбрать для проверки и оптимизации",
                                    "选择进行检查和优化"
                                )
                            )
                        }
                    }
                    if (linkedRelays.isNotEmpty()) {
                        Text(
                            localText("زیرمجموعه‌های Relay", "Relay child servers", "Дочерние Relay-серверы", "中继子服务器"),
                            style = MaterialTheme.typography.titleSmall
                        )
                        linkedRelays.forEach { relay ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("• ${relay.name.ifBlank { "Relay" }}")
                                Text(relay.ip)
                            }
                            OutlinedButton(
                                onClick = {
                                    ServerRepository.selectServer(relay.id)
                                    expandedServerId = relay.id
                                    navController.navigate(Routes.ServerSettings)
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(localText(
                                    "باز کردن تنظیمات ریلی",
                                    "Open Relay settings",
                                    "Открыть настройки Relay",
                                    "打开中继设置"
                                ))
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            expandedServerId = if (expanded) "" else server.id
                            ServerRepository.selectServer(server.id)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (expanded) "Hide server tools" else "Open server tools")
                    }
                    if (expanded) {
                    val backupBotConfigured = server.marzbanTelegramBotToken.isNotBlank() &&
                        server.ownerTelegramId.isNotBlank()
                    Button(
                        enabled = backupRunningId == null && backupBotConfigured,
                        onClick = {
                            backupRunningId = server.id
                            backupMessage = localText(
                                "در حال ساخت و ارسال مستقیم بکاپ به ربات معرفی‌شده…",
                                "Creating and sending the backup directly to the configured bot…"
                            )
                            scope.launch {
                                val result = telegramBackupService.send(server)
                                backupMessage = if (result.success) {
                                    localText(
                                        "بکاپ به رباتی که توکن آن در اطلاعات اولیه ثبت شده بود و برای شناسه عددی ادمین ارسال شد.",
                                        "The backup was sent through the bot token from the initial information to the numeric administrator ID."
                                    )
                                } else result.message
                                backupRunningId = null
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(localText(
                            if (backupRunningId == server.id) "در حال ارسال مستقیم به ربات…" else "ارسال بکاپ به ربات اطلاعات اولیه",
                            if (backupRunningId == server.id) "Sending directly to the bot…" else "Send backup to the bot from initial setup"
                        ))
                    }
                    if (!backupBotConfigured) {
                        Text(
                            localText(
                                "برای ارسال مستقیم، Bot Token و شناسه عددی ادمین را در اطلاعات اولیه این سرور ثبت کنید.",
                                "To send directly, save the Bot Token and numeric administrator ID in this server's initial information."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            ServerRepository.selectServer(server.id)
                            navController.navigate(Routes.ServerSettings)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(localText(
                            "تنظیمات سرور، دامنه و Inbound",
                            "Server, domain and inbound settings",
                            "Настройки сервера, домена и входящих",
                            "服务器、域名和入站设置"
                        ))
                    }
                    OutlinedButton(
                        onClick = {
                            ServerRepository.selectServer(server.id)
                            navController.navigate(Routes.ServerTerminal)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Server terminal")
                    }
                    Button(
                        onClick = {
                            ServerRepository.selectServer(server.id)
                            navController.navigate(Routes.ConfigurationCheck)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(localText("بررسی و رفع ایراد کانفیگ‌ها", "Check and repair configurations", "Проверить и исправить конфигурации", "检查并修复配置")) }
                    OutlinedButton(
                        onClick = {
                            ServerRepository.selectServer(server.id)
                            navController.navigate(Routes.SwapManagement)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(localText("مدیریت حافظه Swap", "Manage Swap memory", "Управление Swap", "管理交换内存"))
                    }
                    OutlinedButton(
                        onClick = {
                            ServerRepository.selectServer(server.id)
                            navController.navigate(Routes.ServerCleanup)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            localText(
                                "پاک کردن برنامه‌های همین سرور",
                                "Clean applications on this server",
                                "Очистить приложения этого сервера",
                                "清理此服务器上的应用"
                            ),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    if (!server.isRelayServer) {
                        OutlinedButton(
                            onClick = {
                                ServerRepository.selectServer(server.id)
                                navController.navigate(Routes.Relay)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(localText("تنظیم ریلی برای این سرور", "Configure Relay for this server", "Настроить Relay для сервера", "为此服务器配置中继")) }
                    }
                    OutlinedButton(
                        onClick = { pendingDeleteId = server.id },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            localText(
                                "حذف از فهرست سرورها",
                                "Remove from server list",
                                "Удалить из списка серверов",
                                "从服务器列表中删除"
                            ),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    }
                }
            }
        }
    }
}
