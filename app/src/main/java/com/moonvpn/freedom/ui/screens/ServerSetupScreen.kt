package com.moonvpn.freedom.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.material3.TextButton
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
import com.moonvpn.freedom.data.auth.AuthSessionRepository
import com.moonvpn.freedom.data.model.ServerInfo
import com.moonvpn.freedom.data.repository.ServerRepository
import com.moonvpn.freedom.feature.setup.ServerSetupInput
import com.moonvpn.freedom.feature.setup.ServerSetupValidator
import com.moonvpn.freedom.localization.localText
import com.moonvpn.freedom.navigation.Routes
import com.moonvpn.freedom.ui.components.WizardBackButton

@Composable
fun ServerSetupScreen(navController: NavController) {
    val initial = remember { ServerRepository.consumeSetupInitial() }
    val accountEmail = remember { AuthSessionRepository.current()?.email.orEmpty().trim() }
    val panelLessServers = remember {
        ServerRepository.listServers().filter { it.panelName.isBlank() }
    }

    var currentId by remember { mutableStateOf(initial?.id.orEmpty()) }
    var serverName by remember { mutableStateOf(initial?.name.orEmpty()) }
    var serverIp by remember { mutableStateOf(initial?.ip.orEmpty()) }
    var domain by remember { mutableStateOf(initial?.domain.orEmpty()) }
    var sslEmail by remember {
        mutableStateOf(initial?.sslEmail?.takeIf(String::isNotBlank) ?: accountEmail)
    }
    var sshUsername by remember {
        mutableStateOf(initial?.sshUsername?.takeIf(String::isNotBlank) ?: "root")
    }
    var sshPassword by remember { mutableStateOf(initial?.sshPassword.orEmpty()) }
    var sshPort by remember { mutableStateOf((initial?.sshPort ?: 22).toString()) }
    var panelUsername by remember { mutableStateOf(initial?.panelUsername.orEmpty()) }
    var panelPassword by remember { mutableStateOf(initial?.panelPassword.orEmpty()) }
    var marzbanTelegramChatId by remember {
        mutableStateOf(initial?.marzbanTelegramChatId.orEmpty())
    }
    var marzbanTelegramBotToken by remember {
        mutableStateOf(initial?.marzbanTelegramBotToken.orEmpty())
    }
    var relayEnabled by remember { mutableStateOf(initial?.hasRelay ?: false) }
    var relayIp by remember { mutableStateOf(initial?.relayIp.orEmpty()) }
    var relayUsername by remember {
        mutableStateOf(initial?.relayUsername?.takeIf(String::isNotBlank) ?: "root")
    }
    var relayPassword by remember { mutableStateOf(initial?.relayPassword.orEmpty()) }
    var relayPort by remember { mutableStateOf((initial?.relayPort ?: 22).toString()) }
    var panelName by remember { mutableStateOf(initial?.panelName.orEmpty()) }
    var panelUrl by remember { mutableStateOf(initial?.panelUrl.orEmpty()) }
    var installedInbounds by remember { mutableStateOf(initial?.installedInbounds.orEmpty()) }
    var errors by remember { mutableStateOf(emptyList<String>()) }
    var savedNotice by remember { mutableStateOf(false) }

    fun input() = ServerSetupInput(
        serverIp, domain, sslEmail, sshUsername, sshPassword, sshPort,
        panelUsername, panelPassword, relayEnabled, relayIp, relayUsername,
        relayPassword, relayPort
    )

    fun draft() = ServerInfo(
        id = currentId,
        name = serverName.trim(),
        ip = serverIp.trim(),
        domain = domain.trim().lowercase(),
        sslEmail = sslEmail.trim(),
        sshUsername = sshUsername.trim(),
        sshPassword = sshPassword,
        sshPort = sshPort.toIntOrNull() ?: 22,
        panelUsername = panelUsername.trim(),
        panelPassword = panelPassword,
        marzbanTelegramChatId = marzbanTelegramChatId.trim(),
        marzbanTelegramBotToken = marzbanTelegramBotToken.trim(),
        hasRelay = relayEnabled,
        relayIp = if (relayEnabled) relayIp.trim() else "",
        relayUsername = if (relayEnabled) relayUsername.trim() else "",
        relayPassword = if (relayEnabled) relayPassword else "",
        relayPort = if (relayEnabled) relayPort.toIntOrNull() ?: 22 else 22,
        panelName = panelName,
        panelUrl = panelUrl,
        installedInbounds = installedInbounds
    )

    fun persistDraft() {
        if (serverIp.isNotBlank() || sshPassword.isNotBlank() || domain.isNotBlank()) {
            ServerRepository.saveServer(draft())
        }
    }

    fun load(server: ServerInfo) {
        ServerRepository.selectServer(server.id)
        currentId = server.id
        serverName = server.name
        serverIp = server.ip
        domain = server.domain
        sslEmail = server.sslEmail.ifBlank { accountEmail }
        sshUsername = server.sshUsername.ifBlank { "root" }
        sshPassword = server.sshPassword
        sshPort = server.sshPort.toString()
        panelUsername = server.panelUsername
        panelPassword = server.panelPassword
        marzbanTelegramChatId = server.marzbanTelegramChatId
        marzbanTelegramBotToken = server.marzbanTelegramBotToken
        relayEnabled = server.hasRelay
        relayIp = server.relayIp
        relayUsername = server.relayUsername.ifBlank { "root" }
        relayPassword = server.relayPassword
        relayPort = server.relayPort.toString()
        panelName = server.panelName
        panelUrl = server.panelUrl
        installedInbounds = server.installedInbounds
        errors = emptyList()
        savedNotice = true
    }

    fun save(validatePanelFields: Boolean, addToList: Boolean): Boolean {
        val validation = if (validatePanelFields) {
            ServerSetupValidator.errors(input())
        } else {
            ServerSetupValidator.serverOnlyErrors(input())
        }
        val telegramErrors = if (validatePanelFields) {
            buildList {
                val chatId = marzbanTelegramChatId.trim()
                val token = marzbanTelegramBotToken.trim()
                if (chatId.isNotBlank() || token.isNotBlank()) {
                    if (!chatId.matches(Regex("^-?[0-9]+$"))) {
                        add("Marzban Telegram Chat ID must be numeric.")
                    }
                    if (!token.matches(Regex("^[0-9]+:[A-Za-z0-9_-]{20,}$"))) {
                        add("Enter a valid Marzban Telegram Bot Token, or leave both Telegram fields empty.")
                    }
                }
            }
        } else emptyList()
        errors = validation + telegramErrors
        if (errors.isNotEmpty()) return false
        ServerRepository.saveServer(draft())
        if (addToList) {
            val saved = ServerRepository.saveCurrentToList(
                panelName = panelName,
                panelUrl = panelUrl,
                installedInbounds = installedInbounds,
                displayName = serverName
            )
            currentId = saved.id
        }
        savedNotice = true
        return true
    }

    fun goBack() {
        persistDraft()
        navController.popBackStack()
    }
    BackHandler(onBack = ::goBack)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        WizardBackButton(::goBack)
        Text(
            localText(
                "اطلاعات سرور و مدیر پنل",
                "Server and panel administrator",
                "Сервер и администратор панели",
                "服务器和面板管理员"
            ),
            style = MaterialTheme.typography.headlineSmall
        )
        Text(
            localText(
                "اطلاعات و رمزها به‌صورت رمزگذاری‌شده فقط روی همین گوشی ذخیره می‌شوند.",
                "Server details and passwords are encrypted and stored only on this device.",
                "Данные и пароли шифруются и хранятся только на этом устройстве.",
                "服务器信息和密码仅加密保存在此设备上。"
            )
        )

        if (panelLessServers.isNotEmpty()) {
            Text(
                localText(
                    "انتخاب سرور ذخیره‌شده بدون پنل",
                    "Choose a saved server without a panel",
                    "Выберите сохранённый сервер без панели",
                    "选择未安装面板的已保存服务器"
                ),
                style = MaterialTheme.typography.titleMedium
            )
            panelLessServers.forEach { server ->
                OutlinedButton(
                    onClick = { load(server) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("${server.name.ifBlank { server.ip }} — ${server.ip}")
                }
            }
        }

        SetupField(serverName, { serverName = it }, "Server name (optional)", "Example: Germany VPS")
        SetupField(serverIp, { serverIp = it }, "Server IP / Host", "Example: 203.0.113.10")
        SetupField(domain, { domain = it }, "Panel domain", "Example: panel.example.com")
        SetupField(
            sslEmail,
            { sslEmail = it },
            "Email for SSL",
            "Example: owner@example.com",
            email = true
        )
        if (accountEmail.isNotBlank() && sslEmail != accountEmail) {
            OutlinedButton(
                onClick = { sslEmail = accountEmail },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    localText(
                        "استفاده از ایمیل حساب: $accountEmail",
                        "Use account email: $accountEmail",
                        "Использовать почту аккаунта: $accountEmail",
                        "使用账户邮箱：$accountEmail"
                    )
                )
            }
        }
        SetupField(sshUsername, { sshUsername = it }, "SSH username", "Example: root")
        SetupField(
            sshPassword, { sshPassword = it }, "SSH password", "Example: StrongSshPassword!",
            password = true
        )
        SetupField(
            sshPort, { sshPort = it.filter(Char::isDigit) }, "SSH port", "Example: 22",
            numeric = true
        )

        Text(
            localText("حساب ورود به پنل", "Panel login account", "Учётная запись панели", "面板登录账户"),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 8.dp)
        )
        SetupField(panelUsername, { panelUsername = it }, "Panel username", "Example: paneladmin")
        SetupField(
            panelPassword, { panelPassword = it }, "Panel password (12+)",
            "Example: StrongPanelPassword!", password = true
        )

        Text(
            localText(
                "بکاپ خودکار تلگرام مرزبان (اختیاری)",
                "Marzban automatic Telegram backup (optional)",
                "Marzban Telegram backup (optional)",
                "Marzban Telegram backup (optional)"
            ),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 8.dp)
        )
        Text(
            localText(
                "اگر هر دو مقدار را وارد کنید، بکاپ رسمی مرزبان هر ۲۴ ساعت برای این Chat ID ارسال می‌شود. توکن مانند رمز به‌صورت رمزگذاری‌شده روی گوشی ذخیره می‌شود.",
                "When both values are provided, Marzban's official backup service sends a backup to this Chat ID every 24 hours. The token is encrypted on this device.",
                "Both values are required to enable official Marzban backups.",
                "Both values are required to enable official Marzban backups."
            ),
            style = MaterialTheme.typography.bodySmall
        )
        SetupField(
            marzbanTelegramChatId,
            { marzbanTelegramChatId = it.filter { character -> character.isDigit() || character == '-' } },
            "Telegram Chat ID",
            "Example: 123456789",
            numeric = true
        )
        SetupField(
            marzbanTelegramBotToken,
            { marzbanTelegramBotToken = it },
            "Marzban backup Bot Token",
            "Example: 123456789:AAExampleToken",
            password = true
        )

        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Checkbox(checked = relayEnabled, onCheckedChange = { relayEnabled = it })
            Text(localText("استفاده از سرور Relay", "Use a Relay server", "Использовать Relay", "使用中继服务器"))
        }
        if (relayEnabled) {
            Text(localText("اطلاعات Relay", "Relay details", "Данные Relay", "中继信息"),
                style = MaterialTheme.typography.titleMedium)
            SetupField(relayIp, { relayIp = it }, "Relay IP / Host", "Example: 198.51.100.20")
            SetupField(relayUsername, { relayUsername = it }, "Relay SSH username", "Example: root")
            SetupField(
                relayPassword, { relayPassword = it }, "Relay SSH password",
                "Example: StrongRelayPassword!", password = true
            )
            SetupField(
                relayPort, { relayPort = it.filter(Char::isDigit) }, "Relay SSH port", "Example: 22",
                numeric = true
            )
        }

        errors.forEach { Text(it, color = MaterialTheme.colorScheme.error) }
        if (savedNotice) {
            Text(
                localText(
                    "اطلاعات سرور به‌صورت امن روی این گوشی ذخیره شد.",
                    "Server information was saved securely on this device.",
                    "Данные сервера безопасно сохранены на устройстве.",
                    "服务器信息已安全保存在此设备上。"
                ),
                color = MaterialTheme.colorScheme.primary
            )
        }

        OutlinedButton(
            onClick = {
                if (!save(validatePanelFields = false, addToList = true)) return@OutlinedButton
                navController.navigate(Routes.SavedServers) {
                    popUpTo(Routes.SavedServers) { inclusive = true }
                    launchSingleTop = true
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                localText(
                    "ذخیره در فهرست بدون نصب پنل",
                    "Save to list without installing a panel",
                    "Сохранить без установки панели",
                    "保存到列表但不安装面板"
                )
            )
        }

        Button(
            onClick = {
                if (!save(validatePanelFields = true, addToList = true)) return@Button
                navController.navigate(Routes.ConnectionCheck)
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(localText("ذخیره و بررسی اتصال", "Save and check connection", "Сохранить и проверить", "保存并检查连接"))
        }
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
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = { Text(example) },
        singleLine = true,
        visualTransformation = if (password && !visible) PasswordVisualTransformation() else VisualTransformation.None,
        trailingIcon = if (password) {
            {
                TextButton(onClick = { visible = !visible }) {
                    Text(if (visible) localText("مخفی", "Hide", "Hide", "Hide") else localText("نمایش", "Show", "Show", "Show"))
                }
            }
        } else {
            null
        },
        keyboardOptions = KeyboardOptions(
            keyboardType = when {
                password && !visible -> KeyboardType.Password
                numeric -> KeyboardType.Number
                email -> KeyboardType.Email
                else -> KeyboardType.Text
            }
        ),
        modifier = Modifier.fillMaxWidth()
    )
}
