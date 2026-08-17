package com.moonvpn.freedom.feature.relay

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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.moonvpn.freedom.data.model.ServerInfo
import com.moonvpn.freedom.data.repository.ServerRepository
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.localization.localText
import com.moonvpn.freedom.navigation.Routes
import com.moonvpn.freedom.provisioning.RelayTunnelService
import com.moonvpn.freedom.ui.components.WizardBackButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private enum class RelayWizardStep { MAIN_DNS, CONFIGURE, CHANGE_DNS, COMPLETE }

@Composable
fun RelayScreen(navController: NavController) {
    val main = ServerRepository.getServer()
    val uriHandler = LocalUriHandler.current
    val service = remember { RelayTunnelService() }
    val scope = rememberCoroutineScope()
    var relayIp by remember { mutableStateOf(main?.relayIp.orEmpty()) }
    var relayUsername by remember { mutableStateOf(main?.relayUsername?.ifBlank { "ubuntu" } ?: "ubuntu") }
    var relayPassword by remember { mutableStateOf(main?.relayPassword.orEmpty()) }
    var relayPasswordVisible by remember { mutableStateOf(false) }
    var relayPort by remember { mutableStateOf((main?.relayPort ?: 22).toString()) }
    var step by remember(main?.hasRelay) {
        mutableStateOf(
            // Saved Relay credentials do not prove that the tunnel and port
            // forwarding were installed. Re-run the idempotent configure step.
            if (main?.hasRelay == true) RelayWizardStep.CONFIGURE
            else RelayWizardStep.MAIN_DNS
        )
    }
    var running by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding()
            .navigationBarsPadding().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        WizardBackButton(navController::popBackStack)
        Text(
            localText("راه‌اندازی مرحله‌ای ریلی", "Step-by-step Relay setup", "Пошаговая настройка Relay", "分步设置中继"),
            style = MaterialTheme.typography.headlineSmall
        )
        if (main == null || main.id.isBlank()) {
            Text(localText(
                "ابتدا سرور اصلی را از فهرست سرورها انتخاب کنید.",
                "First select the main server from the saved-server list.",
                "Сначала выберите основной сервер из списка.",
                "请先从服务器列表中选择主服务器。"
            ))
            return@Column
        }
        Text("Main: ${main.name.ifBlank { main.ip }} (${main.ip})")
        Text("Domain: ${main.domain}")
        if (step == RelayWizardStep.MAIN_DNS) {
            Text(localText(
                "مرحله ۱: دامنه باید فعلاً به سرور اصلی اشاره کند. برنامه ابتدا DNS و HTTPS فعلی را بررسی می‌کند؛ هنوز DNS را تغییر ندهید.",
                "Step 1: the domain must still point to the main server. The app verifies DNS and HTTPS first; do not change DNS yet.",
                "Шаг 1: домен пока должен указывать на основной сервер. Сначала приложение проверит DNS и HTTPS; пока не меняйте DNS.",
                "步骤 1：域名目前必须仍指向主服务器。应用会先检查 DNS 和 HTTPS；暂时不要更改 DNS。"
            ))
        } else if (step == RelayWizardStep.CONFIGURE) {
            Text(localText(
                "اکنون برنامه تونل رمزگذاری‌شده و انتقال پورت‌ها را می‌سازد. پس از موفقیت، رکورد A دامنه را به IP ریلی ($relayIp) برگردانید؛ اگر اکنون به ریلی اشاره می‌کند، آن را تغییر ندهید و در مرحله بعد تأیید کنید.",
                "The app will now create the encrypted tunnel and port forwarding. After it succeeds, point the domain A record to Relay ($relayIp). If it already points there, leave it unchanged and confirm on the next step.",
                "Приложение создаст зашифрованный туннель и перенаправление портов. После успеха направьте A-запись домена на Relay ($relayIp). Если она уже указывает туда, ничего не меняйте и подтвердите на следующем шаге.",
                "应用现在将创建加密隧道和端口转发。成功后，请将域名 A 记录指向中继 ($relayIp)。如果已指向中继，请保持不变并在下一步确认。"
            ))
        }

        OutlinedTextField(relayIp, { relayIp = it.trim() }, label = { Text("Relay IP") },
            singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(relayUsername, { relayUsername = it },
            label = { Text("Relay SSH username") }, singleLine = true,
            modifier = Modifier.fillMaxWidth())
        OutlinedTextField(relayPassword, { relayPassword = it },
            label = { Text("Relay SSH password") }, singleLine = true,
            visualTransformation = if (relayPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                TextButton(onClick = { relayPasswordVisible = !relayPasswordVisible }) {
                    Text(if (relayPasswordVisible) localText("مخفی", "Hide", "Hide", "Hide") else localText("نمایش", "Show", "Show", "Show"))
                }
            },
            modifier = Modifier.fillMaxWidth())
        OutlinedTextField(relayPort, { relayPort = it.filter(Char::isDigit) },
            label = { Text("Relay SSH port") }, singleLine = true,
            modifier = Modifier.fillMaxWidth())

        if (running) CircularProgressIndicator()
        when (step) {
            RelayWizardStep.MAIN_DNS -> Button(
                enabled = !running && relayFieldsValid(relayIp, relayUsername, relayPassword, relayPort),
                onClick = {
                    running = true
                    status = null
                    scope.launch {
                        try {
                            val checked = service.verifyDomainBeforeSetup(
                                main.toConnectionInfo(), main.domain
                            )
                            status = checked.message
                            if (checked.success) step = RelayWizardStep.CONFIGURE
                        } catch (error: Throwable) {
                            if (error is CancellationException) throw error
                            status = error.message ?: "Relay DNS verification failed."
                        } finally {
                            running = false
                        }
                    }
                }, modifier = Modifier.fillMaxWidth()
            ) { Text(localText("تأیید DNS و HTTPS سرور اصلی", "Verify main-server DNS and HTTPS", "Проверить DNS и HTTPS основного сервера", "验证主服务器 DNS 和 HTTPS")) }

            RelayWizardStep.CONFIGURE -> Button(
                enabled = !running,
                onClick = {
                    running = true
                    status = null
                    scope.launch {
                        try {
                            val relay = relayConnection(
                                relayIp, relayUsername, relayPassword, relayPort
                            )
                            val configured = service.configure(
                                main.toConnectionInfo(), relay, main.domain, main.installedInbounds
                            )
                            if (configured.success) {
                                status = localText(
                                    "مسیر رمزگذاری‌شدهٔ ریلی و انتقال پورت‌ها با موفقیت ساخته و آزمایش شد.",
                                    "The encrypted Relay path and port forwarding were created and verified.",
                                    "Зашифрованный маршрут Relay и перенаправление портов созданы и проверены.",
                                    "加密中继路径和端口转发已创建并验证。"
                                )
                                ServerRepository.updateRelay(
                                    relayIp, relayUsername, relayPassword,
                                    relayPort.toIntOrNull() ?: 22
                                )
                                ServerRepository.saveCurrentToList(
                                    main.panelName, main.panelUrl,
                                    main.installedInbounds, main.name
                                )
                                step = RelayWizardStep.CHANGE_DNS
                            } else {
                                status = configured.message
                            }
                        } catch (error: Throwable) {
                            if (error is CancellationException) throw error
                            status = error.message ?: "Relay configuration failed."
                        } finally {
                            running = false
                        }
                    }
                }, modifier = Modifier.fillMaxWidth()
            ) { Text(localText("ساخت تونل و انتقال پورت‌ها", "Create tunnel and forward ports", "Создать туннель и перенаправить порты", "创建隧道并转发端口")) }

            RelayWizardStep.CHANGE_DNS -> {
                Text(
                    localText(
                        "تونل آماده است. اکنون رکورد A دامنه ${main.domain} را از ${main.ip} به $relayIp تغییر دهید. اگر ریلی IPv6 ندارد، رکورد AAAA قبلی را حذف کنید. سپس منتظر انتشار DNS بمانید و دکمهٔ زیر را بزنید.",
                        "The tunnel is ready. Change the A record for ${main.domain} from ${main.ip} to $relayIp. If Relay has no IPv6, remove the old AAAA record. Wait for DNS propagation, then press the button below.",
                        "Туннель готов. Измените A-запись ${main.domain} с ${main.ip} на $relayIp. Если у Relay нет IPv6, удалите старую AAAA-запись. Дождитесь обновления DNS и нажмите кнопку ниже.",
                        "隧道已就绪。请将 ${main.domain} 的 A 记录从 ${main.ip} 改为 $relayIp。若中继没有 IPv6，请删除旧的 AAAA 记录。等待 DNS 生效后点击下方按钮。"
                    ),
                    color = MaterialTheme.colorScheme.primary
                )
                Button(
                    enabled = !running,
                    onClick = {
                        running = true
                        status = null
                        scope.launch {
                            try {
                                val relay = relayConnection(
                                    relayIp, relayUsername, relayPassword, relayPort
                                )
                                val checked = service.verifyDomainAfterSwitch(
                                    main.toConnectionInfo(), relay, main.domain
                                )
                                if (checked.success) {
                                    status = checked.message
                                    step = RelayWizardStep.COMPLETE
                                } else {
                                    status = localText(
                                        "HTTPS روی Relay آماده نیست؛ برنامه در حال تعمیر تونل و انتقال پورت‌هاست…",
                                        "Relay HTTPS is not ready; repairing the tunnel and port forwarding…",
                                        "HTTPS на Relay не готов; исправляется туннель и перенаправление портов…",
                                        "中继 HTTPS 尚未就绪；正在修复隧道和端口转发…"
                                    )
                                    val repaired = service.configure(
                                        main.toConnectionInfo(), relay, main.domain,
                                        main.installedInbounds
                                    )
                                    if (!repaired.success) {
                                        status = localText(
                                            "تعمیر Relay ناموفق بود: ${repaired.message}",
                                            "Relay repair failed: ${repaired.message}",
                                            "Не удалось исправить Relay: ${repaired.message}",
                                            "中继修复失败：${repaired.message}"
                                        )
                                    } else {
                                        val retried = service.verifyDomainAfterSwitch(
                                            main.toConnectionInfo(), relay, main.domain
                                        )
                                        status = retried.message
                                        if (retried.success) step = RelayWizardStep.COMPLETE
                                    }
                                }
                            } catch (error: Throwable) {
                                if (error is CancellationException) throw error
                                status = error.message ?: "Final Relay verification failed."
                            } finally {
                                running = false
                            }
                        }
                    }, modifier = Modifier.fillMaxWidth()
                ) { Text(localText("DNS را تغییر دادم؛ مسیر را آزمایش کن", "DNS changed; test the route", "DNS изменён; проверить маршрут", "DNS 已更改；测试路径")) }
            }

            RelayWizardStep.COMPLETE -> {
                Text(
                    localText(
                        "ریلی آماده است؛ DNS، HTTPS، تونل رمزگذاری‌شده و مسیر انتقال تأیید شدند.",
                        "Relay is ready; DNS, HTTPS, the encrypted tunnel and forwarding path were verified.",
                        "Relay готов: DNS, HTTPS, зашифрованный туннель и маршрут проверены.",
                        "中继已就绪；DNS、HTTPS、加密隧道和转发路径均已验证。"
                    ),
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.titleMedium
                )
                Button(
                    onClick = {
                        val target = main.panelUrl.ifBlank { "https://${main.domain}" }
                        uriHandler.openUri(
                            if (target.startsWith("http://") || target.startsWith("https://")) {
                                target
                            } else {
                                "https://$target"
                            }
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(localText(
                        "باز کردن پنل", "Open panel", "Открыть панель", "打开面板"
                    ))
                }
                OutlinedButton(
                    onClick = {
                        navController.navigate(Routes.SavedServers) {
                            popUpTo(Routes.SavedServers) { inclusive = true }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(localText(
                        "بازگشت به فهرست سرورها",
                        "Back to server list",
                        "Вернуться к списку серверов",
                        "返回服务器列表"
                    ))
                }
            }
        }
        status?.let {
            Text(it, color = if (it.contains("not", true) || it.contains("fail", true))
                MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
        }
    }
}

private fun relayFieldsValid(ip: String, user: String, password: String, port: String) =
    ip.isNotBlank() && user.isNotBlank() && password.isNotBlank() &&
        (port.toIntOrNull()?.let { it in 1..65535 } == true)

private fun relayConnection(ip: String, user: String, password: String, port: String) =
    ServerConnectionInfo(ip, port.toIntOrNull() ?: 22, user.trim(), password)

private fun ServerInfo.toConnectionInfo() = ServerConnectionInfo(
    host = ip, port = sshPort, username = sshUsername, password = sshPassword,
    domain = domain, email = sslEmail, panelUsername = panelUsername,
    panelPassword = panelPassword
)
