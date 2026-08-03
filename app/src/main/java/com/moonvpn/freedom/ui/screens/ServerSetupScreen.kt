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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.moonvpn.freedom.data.model.ServerInfo
import com.moonvpn.freedom.data.repository.ServerRepository
import com.moonvpn.freedom.feature.setup.ServerSetupInput
import com.moonvpn.freedom.feature.setup.ServerSetupValidator
import com.moonvpn.freedom.localization.localText
import com.moonvpn.freedom.navigation.Routes
import com.moonvpn.freedom.ui.components.WizardBackButton

@Composable
fun ServerSetupScreen(navController: NavController) {
    val savedServer = remember { ServerRepository.getServer() }
    var serverIp by remember { mutableStateOf(savedServer?.ip.orEmpty()) }
    var domain by remember { mutableStateOf(savedServer?.domain.orEmpty()) }
    var sslEmail by remember { mutableStateOf(savedServer?.sslEmail.orEmpty()) }
    var sshUsername by remember {
        mutableStateOf(savedServer?.sshUsername?.takeIf(String::isNotBlank) ?: "root")
    }
    var sshPassword by remember { mutableStateOf(savedServer?.sshPassword.orEmpty()) }
    var sshPort by remember { mutableStateOf((savedServer?.sshPort ?: 22).toString()) }
    var panelUsername by remember { mutableStateOf(savedServer?.panelUsername.orEmpty()) }
    var panelPassword by remember { mutableStateOf(savedServer?.panelPassword.orEmpty()) }
    var relayEnabled by remember { mutableStateOf(savedServer?.hasRelay ?: false) }
    var relayIp by remember { mutableStateOf(savedServer?.relayIp.orEmpty()) }
    var relayUsername by remember {
        mutableStateOf(savedServer?.relayUsername?.takeIf(String::isNotBlank) ?: "root")
    }
    var relayPassword by remember { mutableStateOf(savedServer?.relayPassword.orEmpty()) }
    var relayPort by remember { mutableStateOf((savedServer?.relayPort ?: 22).toString()) }
    var errors by remember { mutableStateOf(emptyList<String>()) }
    var savedNotice by remember { mutableStateOf(false) }

    fun input() = ServerSetupInput(
        serverIp, domain, sslEmail, sshUsername, sshPassword, sshPort,
        panelUsername, panelPassword, relayEnabled, relayIp, relayUsername,
        relayPassword, relayPort
    )

    fun saveCurrentServer(): Boolean {
        val validation = ServerSetupValidator.errors(input())
        errors = validation
        if (validation.isNotEmpty()) return false
        ServerRepository.saveServer(
            ServerInfo(
                ip = serverIp.trim(),
                domain = domain.trim().lowercase(),
                sslEmail = sslEmail.trim(),
                sshUsername = sshUsername.trim(),
                sshPassword = sshPassword,
                sshPort = sshPort.toInt(),
                panelUsername = panelUsername.trim(),
                panelPassword = panelPassword,
                hasRelay = relayEnabled,
                relayIp = relayIp.trim(),
                relayUsername = relayUsername.trim(),
                relayPassword = relayPassword,
                relayPort = relayPort.toIntOrNull() ?: 22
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
        Text(
            localText(
                fa = "اطلاعات سرور و مدیر پنل",
                en = "Server and panel administrator",
                ru = "Сервер и администратор панели",
                zh = "服务器和面板管理员"
            ),
            style = MaterialTheme.typography.headlineSmall
        )
        Text(
            localText(
                fa = "رمزهای SSH فقط تا پایان همین فرایند در حافظه نگهداری می‌شوند.",
                en = "SSH passwords are kept in memory only for this setup.",
                ru = "Пароли SSH хранятся только в памяти во время настройки.",
                zh = "SSH 密码仅在本次设置期间保存在内存中。"
            )
        )

        SetupField(serverIp, { serverIp = it }, "Server IP / Host")
        SetupField(domain, { domain = it }, "Panel domain")
        SetupField(sslEmail, { sslEmail = it }, "Email for SSL")
        SetupField(sshUsername, { sshUsername = it }, "SSH username")
        SetupField(sshPassword, { sshPassword = it }, "SSH password", true)
        SetupField(sshPort, { sshPort = it.filter(Char::isDigit) }, "SSH port")

        Text(
            localText(
                fa = "حساب ورود به پنل",
                en = "Panel login account",
                ru = "Учётная запись панели",
                zh = "面板登录账户"
            ),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 8.dp)
        )
        SetupField(panelUsername, { panelUsername = it }, "Panel username")
        SetupField(panelPassword, { panelPassword = it }, "Panel password (12+)", true)

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Checkbox(checked = relayEnabled, onCheckedChange = { relayEnabled = it })
            Text(
                localText(
                    fa = "استفاده از سرور Relay",
                    en = "Use a Relay server",
                    ru = "Использовать Relay-сервер",
                    zh = "使用 Relay 服务器"
                )
            )
        }

        if (relayEnabled) {
            Text(
                localText(
                    fa = "اطلاعات Relay",
                    en = "Relay details",
                    ru = "Данные Relay",
                    zh = "Relay 信息"
                ),
                style = MaterialTheme.typography.titleMedium
            )
            SetupField(relayIp, { relayIp = it }, "Relay IP / Host")
            SetupField(relayUsername, { relayUsername = it }, "Relay SSH username")
            SetupField(relayPassword, { relayPassword = it }, "Relay SSH password", true)
            SetupField(relayPort, { relayPort = it.filter(Char::isDigit) }, "Relay SSH port")
        }

        errors.forEach {
            Text(it, color = MaterialTheme.colorScheme.error)
        }

        if (savedNotice) {
            Text(
                localText(
                    fa = "اطلاعات سرور به‌صورت رمزگذاری‌شده روی این دستگاه ذخیره شد.",
                    en = "Server information was encrypted and saved on this device.",
                    ru = "Данные сервера зашифрованы и сохранены на этом устройстве.",
                    zh = "服务器信息已加密并保存在此设备上。"
                ),
                color = MaterialTheme.colorScheme.primary
            )
        }

        OutlinedButton(
            onClick = { saveCurrentServer() },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                localText(
                    fa = "ذخیره امن اطلاعات سرور",
                    en = "Save server information securely",
                    ru = "Безопасно сохранить данные сервера",
                    zh = "安全保存服务器信息"
                )
            )
        }

        Button(
            onClick = {
                if (!saveCurrentServer()) return@Button
                navController.navigate(Routes.ConnectionCheck)
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                localText(
                    fa = "ذخیره و بررسی اتصال",
                    en = "Save and check connection",
                    ru = "Сохранить и проверить",
                    zh = "保存并检查连接"
                )
            )
        }
    }
}

@Composable
private fun SetupField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    password: Boolean = false
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        visualTransformation =
            if (password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        modifier = Modifier.fillMaxWidth()
    )
}
