package com.moonvpn.freedom.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.moonvpn.freedom.data.auth.AuthSessionRepository
import com.moonvpn.freedom.data.model.ServerInfo
import com.moonvpn.freedom.data.repository.ServerRepository
import com.moonvpn.freedom.data.security.UserIdentityStore
import com.moonvpn.freedom.feature.setup.ServerSetupInput
import com.moonvpn.freedom.feature.setup.ServerSetupValidator
import com.moonvpn.freedom.localization.localText
import com.moonvpn.freedom.navigation.Routes
import com.moonvpn.freedom.ui.components.WizardBackButton

@Composable
fun ServerSetupScreen(navController: NavController) {
    val context = LocalContext.current
    val initial = remember { ServerRepository.consumeSetupInitial() }
    val accountEmail = remember { AuthSessionRepository.current()?.email.orEmpty().trim() }
    val savedServerSuggestions = remember {
        ServerRepository.listServers().filterNot(ServerInfo::isRelayServer)
    }
    val identityStore = remember(context) { UserIdentityStore(context) }
    var savedUserIdentity by remember {
        val saved = identityStore.load()
        val knownEmail = savedServerSuggestions.firstNotNullOfOrNull {
            it.sslEmail.takeIf(String::isNotBlank)
        }.orEmpty()
        mutableStateOf(saved.copy(email = saved.email.ifBlank { knownEmail }))
    }

    var currentId by remember { mutableStateOf(initial?.id.orEmpty()) }
    var serverName by remember { mutableStateOf(initial?.name.orEmpty()) }
    var serverIp by remember { mutableStateOf(initial?.ip.orEmpty()) }
    var domain by remember { mutableStateOf(initial?.domain.orEmpty()) }
    var directDomain by remember { mutableStateOf(initial?.directDomain.orEmpty()) }
    var sslEmail by remember {
        mutableStateOf(
            initial?.sslEmail?.takeIf(String::isNotBlank)
                ?: savedUserIdentity.email.ifBlank { accountEmail }
        )
    }
    var ownerTelegramId by remember {
        mutableStateOf(
            initial?.ownerTelegramId?.takeIf(String::isNotBlank)
                ?: savedUserIdentity.telegramUserId
        )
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
        relayPassword, relayPort, directDomain
    )

    fun draft() = ServerInfo(
        id = currentId,
        name = serverName.trim(),
        ip = serverIp.trim(),
        domain = domain.trim().lowercase(),
        directDomain = directDomain.trim().trimEnd('.').lowercase(),
        sslEmail = sslEmail.trim(),
        sshUsername = sshUsername.trim(),
        sshPassword = sshPassword,
        sshPort = sshPort.toIntOrNull() ?: 22,
        panelUsername = panelUsername.trim(),
        panelPassword = panelPassword,
        marzbanTelegramChatId = marzbanTelegramChatId.trim(),
        marzbanTelegramBotToken = marzbanTelegramBotToken.trim(),
        ownerTelegramId = ownerTelegramId.trim(),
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
        directDomain = server.directDomain
        sslEmail = server.sslEmail.ifBlank { accountEmail }
        sshUsername = server.sshUsername.ifBlank { "root" }
        sshPassword = server.sshPassword
        sshPort = server.sshPort.toString()
        panelUsername = server.panelUsername
        panelPassword = server.panelPassword
        marzbanTelegramChatId = server.marzbanTelegramChatId
        marzbanTelegramBotToken = server.marzbanTelegramBotToken
        ownerTelegramId = server.ownerTelegramId.ifBlank { savedUserIdentity.telegramUserId }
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
                        add("Telegram Chat ID must be numeric.")
                    }
                    if (!token.matches(Regex("^[0-9]+:[A-Za-z0-9_-]{20,}$"))) {
                        add("Enter a valid Telegram Bot Token, or leave both Telegram fields empty.")
                    }
                }
            }
        } else emptyList()
        val ownerErrors = if (ownerTelegramId.isNotBlank() &&
            !ownerTelegramId.matches(Regex("^[1-9][0-9]{0,15}$"))) {
            listOf("Telegram user ID must be a positive numeric ID.")
        } else emptyList()
        errors = validation + telegramErrors + ownerErrors
        if (errors.isNotEmpty()) return false
        savedUserIdentity = identityStore.save(sslEmail, ownerTelegramId)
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

        SavedServerSuggestions(savedServerSuggestions, ::load)

        SetupField(serverName, { serverName = it }, "Server name (optional)", "Example: Germany VPS")
        SetupField(serverIp, { serverIp = it }, "Server IP / Host", "Example: 203.0.113.10")
        SetupField(domain, { domain = it }, "Panel domain", "Example: panel.example.com")
        SetupField(
            directDomain,
            { directDomain = it },
            "Direct connection domain (optional)",
            "Example: direct.example.com"
        )
        Text(
            localText(
                "اختیاری: این دامنه را روی IP سرور اصلی نگه دارید. هنگام استفاده از Relay، دامنه پنل به Relay می‌رود اما اتصال مستقیم از این دامنه و با TLS/SNI دامنه پنل انجام می‌شود.",
                "Optional: keep this domain pointed to the main server IP. With Relay, the panel domain points to Relay while this address provides the direct route using the panel domain for TLS/SNI.",
                "Необязательно: оставьте этот домен направленным на IP основного сервера. Домен панели указывает на Relay, а этот адрес используется для прямого подключения с TLS/SNI домена панели.",
                "可选：让此域名保持指向主服务器 IP。启用中继后，面板域名指向中继，此地址则使用面板域名作为 TLS/SNI 提供直连。"
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.secondary
        )
        UserIdentityFields(
            email = sslEmail,
            telegramUserId = ownerTelegramId,
            saved = savedUserIdentity,
            accountEmail = accountEmail,
            onEmailChange = { sslEmail = it },
            onTelegramUserIdChange = { ownerTelegramId = it }
        )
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

        TelegramBackupFields(
            marzbanTelegramChatId,
            marzbanTelegramBotToken,
            { marzbanTelegramChatId = it },
            { marzbanTelegramBotToken = it }
        )
        RelaySetupFields(
            enabled = relayEnabled,
            ip = relayIp,
            username = relayUsername,
            password = relayPassword,
            port = relayPort,
            onEnabledChange = { relayEnabled = it },
            onIpChange = { relayIp = it },
            onUsernameChange = { relayUsername = it },
            onPasswordChange = { relayPassword = it },
            onPortChange = { relayPort = it }
        )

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
