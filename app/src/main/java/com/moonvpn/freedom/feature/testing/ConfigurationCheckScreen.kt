package com.moonvpn.freedom.feature.testing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.moonvpn.freedom.data.model.ServerInfo
import com.moonvpn.freedom.data.repository.ServerRepository
import com.moonvpn.freedom.data.network.VpnOptimizationService
import androidx.compose.ui.platform.LocalContext
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.installer.PanelInstallerRegistry
import com.moonvpn.freedom.installer.PanelType
import com.moonvpn.freedom.localization.localText
import com.moonvpn.freedom.navigation.Routes
import com.moonvpn.freedom.ui.components.WizardBackButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun ConfigurationCheckScreen(navController: NavController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val server = ServerRepository.getServer()
    val unsupportedPanelText = localText(
        "نوع پنل ذخیره‌شده قابل تشخیص نیست.",
        "The saved panel type is not recognized.",
        "Тип сохранённой панели не распознан.",
        "无法识别已保存的面板类型。"
    )
    var running by remember { mutableStateOf(false) }
    var optimizing by remember { mutableStateOf(false) }
    var repairingPorts by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var optimizationResult by remember { mutableStateOf<String?>(null) }
    var portRepairResult by remember { mutableStateOf<String?>(null) }
    val portRepairService = remember { ServerPortRepairService() }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        WizardBackButton(navController::popBackStack)
        Text(localText("بررسی کانفیگ‌ها", "Configuration check", "Проверка конфигураций", "配置检查"),
            style = MaterialTheme.typography.headlineSmall)
        if (server == null) {
            Text(localText(
                "یک سرور ذخیره‌شده را انتخاب کنید یا اطلاعات سرور را وارد کنید.",
                "Select a saved server or enter server information.",
                "Выберите сохранённый сервер или введите его данные.",
                "请选择已保存的服务器或输入服务器信息。"
            ))
            Button(onClick = { navController.navigate(Routes.SavedServers) },
                modifier = Modifier.fillMaxWidth()) {
                Text(localText("انتخاب از فهرست", "Choose from list", "Выбрать из списка", "从列表选择"))
            }
            Button(onClick = {
                ServerRepository.beginNewServer()
                navController.navigate(Routes.ServerSetup)
            },
                modifier = Modifier.fillMaxWidth()) {
                Text(localText("واردکردن اطلاعات سرور", "Enter server information", "Ввести данные сервера", "输入服务器信息"))
            }
            return@Column
        }
        val panelLabel = server.panelName.ifBlank {
            localText("پنل ثبت نشده", "Panel not recorded", "Панель не указана", "未记录面板")
        }
        Text("${server.name.ifBlank { server.ip }} — $panelLabel")
        if (server.panelName.isBlank()) {
            Text(
                localText(
                    "نام پنل برای این سرور ثبت نشده است؛ بهینه‌سازی شبکه قابل اجراست، اما بررسی اختصاصی پنل پس از ثبت نوع پنل انجام می‌شود.",
                    "This server has no recorded panel type. Network optimization is available, but panel-specific checks require a recorded panel type.",
                    "Тип панели для этого сервера не указан. Оптимизация сети доступна, но для проверки панели нужно указать её тип.",
                    "此服务器尚未记录面板类型。仍可优化网络，但面板专项检查需要先记录面板类型。"
                ),
                color = MaterialTheme.colorScheme.error
            )
        }
        OutlinedButton(
            enabled = !running && !optimizing && !repairingPorts,
            onClick = { navController.navigate(Routes.SavedServers) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                localText(
                    "انتخاب سرور دیگر",
                    "Choose another server",
                    "Выбрать другой сервер",
                    "选择其他服务器"
                )
            )
        }
        Text(localText(
            "با اجازهٔ شما سرویس پنل، Host Settings، پورت‌ها، مسیر UDP و اشتراک آزمایشی بررسی می‌شوند و ایرادهای قابل‌بازیابی اصلاح می‌شوند.",
            "With your permission, the app checks panel services, Host Settings, ports, UDP paths and the test subscription, then repairs recoverable issues.",
            "С вашего разрешения приложение проверит службы панели, Host Settings, порты, UDP и тестовую подписку, а затем исправит устранимые ошибки.",
            "经您授权，应用将检查面板服务、Host Settings、端口、UDP 路径和测试订阅，并修复可恢复的问题。"
        ))
        Text(
            localText(
                "ابتدا VPN همین سرور را وصل کنید و MoonGate را از VPN مستثنا نکنید. دانلود، آپلود و تأخیر واقعی HTTPS با Cloudflare چند بار قبل و بعد سنجیده می‌شود؛ فقط بهبود قابل تکرار حداقل ۱۰٪ نگه داشته می‌شود. این آزمون حدود ۸۰ مگابایت برای هر سرور مصرف دارد. افت یا نتیجه نامطمئن باعث بازگشت تنظیمات می‌شود؛ کاهش پینگ تضمینی نیست.",
                "First connect this server's VPN and do not exclude MoonGate. Repeated HTTPS download, upload and delay tests use Cloudflare before and after tuning. Only repeatable gains of at least 10% are kept. Allow about 80 MB per server. Regression or inconclusive results restore settings; lower ping is not guaranteed.",
                "Умная оптимизация сначала измеряет соединение, сохраняет снимок настроек и включает только безопасные BBR/FQ. При ошибке проверки или заметном ухудшении выполняется автоматический откат.",
                "智能优化会先测量连接并保存网络设置快照，仅启用安全的 BBR/FQ；验证失败或质量明显下降时会自动回滚。"
            )
        )
        Button(
            enabled = !running && !optimizing && !repairingPorts,
            onClick = { navController.navigate(Routes.AutomaticVpn) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(localText(
                "VPN داخلی: آزمایش خودکار همه کانفیگ‌ها",
                "Built-in VPN: automatically test every configuration",
                "Встроенный VPN: автоматический тест конфигураций",
                "内置 VPN：自动测试所有配置"
            ))
        }
        OutlinedButton(
            enabled = !running && !optimizing && !repairingPorts,
            onClick = {
                ServerRepository.selectServer(server.id)
                navController.navigate(Routes.ServerSettings)
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(localText(
                "افزودن/حذف Inbound و Host Settings",
                "Add/remove inbounds and Host Settings",
                "Добавить/удалить inbound и Host Settings",
                "添加/删除入站和 Host Settings"
            ))
        }
        Button(
            enabled = !running && !optimizing && !repairingPorts,
            onClick = {
                repairingPorts = true
                portRepairResult = null
                scope.launch {
                    try {
                        val repaired = portRepairService.openPanelAndInboundPorts(server)
                        portRepairResult = buildString {
                            append(repaired.message)
                            repaired.details.takeIf(String::isNotBlank)?.let {
                                append('\n').append(it)
                            }
                        }
                    } catch (error: Throwable) {
                        if (error is CancellationException) throw error
                        portRepairResult = error.message ?: "Port repair failed."
                    } finally {
                        repairingPorts = false
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(localText(
                "باز کردن پورت‌های پنل و Inboundها",
                "Open panel and inbound ports",
                "Открыть порты панели и inbound",
                "打开面板和入站端口"
            ))
        }
        if (repairingPorts) {
            CircularProgressIndicator()
            Text(localText(
                "برنامه فقط فایروال سیستم‌عامل سرور را تنظیم می‌کند؛ اگر ارائه‌دهنده Cloud Firewall جداگانه دارد، همان پورت‌ها باید آنجا هم باز باشند.",
                "The app updates only the server OS firewall; if the provider has a separate cloud firewall, allow the same ports there too.",
                "Приложение меняет только firewall ОС сервера; если у провайдера есть отдельный cloud firewall, откройте эти порты и там.",
                "应用只更新服务器系统防火墙；如果服务商有独立云防火墙，也需要放行相同端口。"
            ))
        }
        portRepairResult?.let {
            Text(
                it,
                color = if (it.contains("could not", true) || it.contains("failed", true))
                    MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
            )
        }
        Button(
            enabled = !running && !optimizing && !repairingPorts,
            onClick = {
                optimizing = true
                optimizationResult = null
                scope.launch {
                    try {
                        val service = VpnOptimizationService(context, server.toConnectionInfo())
                        val reports = buildList {
                            add(
                                localText("سرور اصلی", "Main server", "Основной сервер", "主服务器") to
                                    service.optimize(server.toConnectionInfo(), rounds = 5)
                            )
                            if (
                                server.hasRelay && server.relayIp.isNotBlank() &&
                                server.relayUsername.isNotBlank() && server.relayPassword.isNotBlank()
                            ) {
                                add(
                                    localText("سرور ریلی", "Relay server", "Relay-сервер", "中继服务器") to
                                        service.optimize(server.toRelayConnectionInfo(), rounds = 5)
                                )
                            }
                        }
                        optimizationResult = reports.joinToString("\n\n") { (label, report) ->
                            formatOptimizationReport(label, report)
                        }
                    } catch (error: Throwable) {
                        if (error is CancellationException) throw error
                        optimizationResult = error.message ?: "Network optimization failed."
                    } finally {
                        optimizing = false
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(localText(
                "اندازه‌گیری و بهینه‌سازی هوشمند شبکه",
                "Measure and smart-optimize network",
                "Измерить и оптимизировать сеть",
                "测量并智能优化网络"
            ))
        }
        if (optimizing) {
            CircularProgressIndicator()
            Text(localText(
                "این مرحله چند دور آزمون قبل و بعد دارد؛ صفحه را باز نگه دارید.",
                "This runs several before/after tests; keep this screen open.",
                "Выполняется несколько тестов до и после; не закрывайте экран.",
                "将执行多轮优化前后测试，请保持此页面打开。"
            ))
        }
        optimizationResult?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        if (running) CircularProgressIndicator()
        Button(
            enabled = !running && !optimizing && !repairingPorts,
            onClick = {
                running = true
                result = null
                scope.launch {
                    try {
                        val panel = runCatching {
                            PanelType.valueOf(server.panelName)
                        }.getOrNull()
                        val adapter = panel?.let(PanelInstallerRegistry::adapterFor)
                        result = if (adapter == null) {
                            unsupportedPanelText
                        } else {
                            val checked = ThreeXUiSavedPlanRepair.run(
                                adapter, server.toConnectionInfo(), server.installedInbounds
                            )
                            buildString {
                                append(checked.message)
                                checked.details.takeIf(String::isNotBlank)?.let {
                                    append("\n").append(it)
                                }
                            }
                        }
                    } catch (error: Throwable) {
                        if (error is CancellationException) throw error
                        result = error.message ?: "Configuration check failed."
                    } finally {
                        running = false
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text(localText("اجازه می‌دهم بررسی و اصلاح شود", "Allow check and repair", "Разрешить проверку и исправление", "允许检查和修复")) }
        result?.let {
            Text(it, color = if (it.contains("failed", true) || it.contains("خطا", true))
                MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
        }
    }
}

private fun ServerInfo.toConnectionInfo() = ServerConnectionInfo(
    host = ip, port = sshPort, username = sshUsername, password = sshPassword,
    domain = domain, email = sslEmail, panelUsername = panelUsername,
    panelPassword = panelPassword, directDomain = directDomain, hasRelay = hasRelay
)

private fun ServerInfo.toRelayConnectionInfo() = ServerConnectionInfo(
    host = relayIp,
    port = relayPort,
    username = relayUsername,
    password = relayPassword,
    domain = domain,
    email = sslEmail,
    panelUsername = panelUsername,
    panelPassword = panelPassword
)
