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
import androidx.compose.ui.platform.LocalContext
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
import com.moonvpn.freedom.feature.vpn.SavedSubscriptionStore
import java.net.URI
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private enum class RelayWizardStep { MAIN_DNS, CONFIGURE, CHANGE_DNS, COMPLETE }

@Composable
fun RelayScreen(navController: NavController) {
    val main = ServerRepository.getServer()
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val service = remember { RelayTunnelService() }
    val scope = rememberCoroutineScope()
    var relayIp by remember { mutableStateOf(main?.relayIp.orEmpty()) }
    var relayUsername by remember { mutableStateOf(main?.relayUsername?.ifBlank { "ubuntu" } ?: "ubuntu") }
    var relayPassword by remember { mutableStateOf(main?.relayPassword.orEmpty()) }
    var relayPasswordVisible by remember { mutableStateOf(false) }
    var relayPort by remember { mutableStateOf((main?.relayPort ?: 22).toString()) }
    val matchingSavedSubscription = remember(main?.id, main?.domain) {
        SavedSubscriptionStore(context).load().firstOrNull { saved ->
            runCatching { URI(saved.source).host }.getOrNull()
                .equals(main?.domain, ignoreCase = true)
        }?.source.orEmpty()
    }
    var subscriptionUrl by remember(main?.id, matchingSavedSubscription) {
        mutableStateOf(main?.subscriptionUrl.orEmpty().ifBlank { matchingSavedSubscription })
    }
    var step by remember(main?.hasRelay) {
        mutableStateOf(
            // Saved Relay credentials do not prove that the tunnel and port
            // forwarding were installed. Re-run the idempotent configure step.
            if (main?.relayReady == true && main.subscriptionUrl.isNotBlank()) {
                RelayWizardStep.COMPLETE
            }
            else if (main?.hasRelay == true) RelayWizardStep.CONFIGURE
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
        Text("Relay / panel domain: ${main.domain}")
        if (main.directDomain.isNotBlank()) {
            Text("Direct connection domain: ${main.directDomain}")
            Text(
                localText(
                    "مسیر مستقیم از ${main.directDomain} استفاده می‌کند، اما TLS/SNI آن ${main.domain} باقی می‌ماند.",
                    "The direct route uses ${main.directDomain}, while its TLS/SNI remains ${main.domain}.",
                    "Прямой маршрут использует ${main.directDomain}, а TLS/SNI остаётся ${main.domain}.",
                    "直连使用 ${main.directDomain}，TLS/SNI 仍为 ${main.domain}。"
                ),
                color = MaterialTheme.colorScheme.secondary
            )
        }
        if (step == RelayWizardStep.MAIN_DNS) {
            Text(localText(
                "مرحله ۱: دامنه پنل باید فعلاً به سرور اصلی اشاره کند. دامنه مستقیم اختیاری نیز باید همیشه روی IP سرور اصلی بماند. هنوز DNS دامنه پنل را تغییر ندهید.",
                "Step 1: the panel domain must still point to the main server. The optional direct domain must always remain on the main-server IP. Do not change the panel-domain DNS yet.",
                "Шаг 1: домен панели пока должен указывать на основной сервер. Необязательный прямой домен всегда должен оставаться на IP основного сервера.",
                "步骤 1：面板域名目前必须指向主服务器；可选直连域名必须始终保留在主服务器 IP。"
            ))
        } else if (step == RelayWizardStep.CONFIGURE) {
            Text(localText(
                "اکنون برنامه تونل رمزگذاری‌شده و انتقال پورت‌ها را می‌سازد. پس از موفقیت فقط رکورد A دامنه ${main.domain} را به ریلی ($relayIp) ببرید و دامنه مستقیم را تغییر ندهید.",
                "The app will create the encrypted tunnel and forwarding. After success, move only ${main.domain} to Relay ($relayIp) and do not change the direct domain.",
                "Приложение создаст туннель и перенаправление. После успеха направьте только ${main.domain} на Relay ($relayIp), не меняя прямой домен.",
                "应用将创建加密隧道和转发。成功后仅将 ${main.domain} 指向中继 ($relayIp)，不要更改直连域名。"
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
        OutlinedTextField(
            value = subscriptionUrl,
            onValueChange = { subscriptionUrl = it.trim() },
            label = {
                Text(localText("لینک HTTPS ساب", "HTTPS subscription URL"))
            },
            supportingText = {
                Text(localText(
                    "برای انتقال و آزمایش پورت واقعی ساب لازم است.",
                    "Required so the real subscription port is forwarded and verified."
                ))
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        if (running) CircularProgressIndicator()
        when (step) {
            RelayWizardStep.MAIN_DNS -> Button(
                enabled = !running && relayFieldsValid(
                    relayIp, relayUsername, relayPassword, relayPort, subscriptionUrl
                ),
                onClick = {
                    running = true
                    status = null
                    scope.launch {
                        try {
                            val checked = service.verifyDomainBeforeSetup(
                                main.toConnectionInfo(), main.domain, main.panelUrl,
                                subscriptionUrl
                            )
                            status = checked.message
                            if (checked.success) {
                                ServerRepository.saveCurrentToList(
                                    main.panelName,
                                    main.panelUrl,
                                    main.installedInbounds,
                                    main.name,
                                    subscriptionUrl
                                )
                                step = RelayWizardStep.CONFIGURE
                            }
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
                                main.toConnectionInfo(), relay, main.domain,
                                main.installedInbounds, main.panelUrl, subscriptionUrl
                            )
                            if (configured.success) {
                                ServerRepository.updateRelay(
                                    relayIp, relayUsername, relayPassword,
                                    relayPort.toIntOrNull() ?: 22,
                                    ready = false
                                )
                                ServerRepository.updateRelayForwardedPorts(
                                    main.id, configured.forwardedPorts
                                )
                                step = RelayWizardStep.CHANGE_DNS
                                status = configured.message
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
                        "تونل آماده است. فقط رکورد A دامنه ${main.domain} را از ${main.ip} به $relayIp تغییر دهید. ${main.directDomain.takeIf(String::isNotBlank)?.let { "دامنه مستقیم $it باید روی ${main.ip} بماند. " }.orEmpty()}اگر ریلی IPv6 ندارد، رکورد AAAA قبلی دامنه ریلی را حذف کنید؛ سپس منتظر انتشار DNS بمانید.",
                        "The tunnel is ready. Change only ${main.domain} from ${main.ip} to $relayIp. ${main.directDomain.takeIf(String::isNotBlank)?.let { "Keep direct domain $it on ${main.ip}. " }.orEmpty()}If Relay has no IPv6, remove the old AAAA record for the Relay domain, then wait for DNS propagation.",
                        "Туннель готов. Перенаправьте только ${main.domain} с ${main.ip} на $relayIp. ${main.directDomain.takeIf(String::isNotBlank)?.let { "Прямой домен $it должен остаться на ${main.ip}. " }.orEmpty()}Затем дождитесь обновления DNS.",
                        "隧道已就绪。仅将 ${main.domain} 从 ${main.ip} 改为 $relayIp。${main.directDomain.takeIf(String::isNotBlank)?.let { "直连域名 $it 必须保留在 ${main.ip}。" }.orEmpty()}然后等待 DNS 生效。"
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
                                    main.toConnectionInfo(), relay, main.domain, main.panelUrl,
                                    subscriptionUrl
                                )
                                if (checked.success) {
                                    ServerRepository.updateRelay(
                                        relayIp, relayUsername, relayPassword,
                                        relayPort.toIntOrNull() ?: 22,
                                        ready = true
                                    )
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
                                        main.installedInbounds, main.panelUrl, subscriptionUrl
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
                                            main.toConnectionInfo(), relay, main.domain,
                                            main.panelUrl, subscriptionUrl
                                        )
                                        status = retried.message
                                        if (retried.success) {
                                            ServerRepository.updateRelay(
                                                relayIp, relayUsername, relayPassword,
                                                relayPort.toIntOrNull() ?: 22,
                                                ready = true
                                            )
                                            step = RelayWizardStep.COMPLETE
                                        }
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
                if (main.directDomain.isNotBlank()) {
                    Text(
                        localText(
                            "دو مسیر ذخیره شده‌اند: Relay = ${main.domain}، مستقیم = ${main.directDomain}، TLS/SNI هر دو = ${main.domain}",
                            "Two routes are saved: Relay = ${main.domain}, direct = ${main.directDomain}, TLS/SNI for both = ${main.domain}",
                            "Сохранены два маршрута: Relay = ${main.domain}, прямой = ${main.directDomain}, TLS/SNI обоих = ${main.domain}",
                            "已保存两条路径：中继 = ${main.domain}，直连 = ${main.directDomain}，两者 TLS/SNI = ${main.domain}"
                        ),
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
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

private fun relayFieldsValid(
    ip: String,
    user: String,
    password: String,
    port: String,
    subscriptionUrl: String
) =
    ip.isNotBlank() && user.isNotBlank() && password.isNotBlank() &&
        subscriptionUrl.startsWith("https://", ignoreCase = true) &&
        (port.toIntOrNull()?.let { it in 1..65535 } == true)

private fun relayConnection(ip: String, user: String, password: String, port: String) =
    ServerConnectionInfo(ip, port.toIntOrNull() ?: 22, user.trim(), password)

private fun ServerInfo.toConnectionInfo() = ServerConnectionInfo(
    host = ip, port = sshPort, username = sshUsername, password = sshPassword,
    domain = domain, email = sslEmail, panelUsername = panelUsername,
    panelPassword = panelPassword
)
