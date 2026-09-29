package com.moonvpn.freedom.feature.installation

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.license.LicenseRepository
import com.moonvpn.freedom.data.repository.ServerRepository
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.installer.InstallationPreflightResult
import com.moonvpn.freedom.installer.InstallationPreflightService
import com.moonvpn.freedom.installer.InstallationTransactionEvent
import com.moonvpn.freedom.installer.InstallationCheckpointRepository
import com.moonvpn.freedom.installer.PanelInstallationCoordinator
import com.moonvpn.freedom.installer.PanelInstallerRegistry
import com.moonvpn.freedom.feature.setup.SetupFlowRepository
import com.moonvpn.freedom.feature.setup.PanelCatalog
import com.moonvpn.freedom.feature.swap.SwapManagementService
import com.moonvpn.freedom.feature.swap.SwapOperationResult
import com.moonvpn.freedom.installer.PanelType
import com.moonvpn.freedom.localization.localText
import com.moonvpn.freedom.ui.components.WizardBackButton
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import com.moonvpn.freedom.navigation.Routes
import com.moonvpn.freedom.maintenance.ServerCleanupService
import com.moonvpn.freedom.maintenance.ServerCleanupResult
import com.moonvpn.freedom.installer.InstallationTransactionStage

private enum class ExistingPanelAction {
    REMOVE_PREVIOUS,
    REPAIR_AND_KEEP,
    INSTALL_ALONGSIDE
}

@Composable
fun InstallationPreflightScreen(navController: NavController) {
    val isPlus = LicenseRepository.isPlus()
    val service = remember { InstallationPreflightService() }
    val swapService = remember { SwapManagementService() }
    val coordinator = remember { PanelInstallationCoordinator() }
    val scope = rememberCoroutineScope()
    val selectedPanel = SetupFlowRepository.current().targetPanel
    // Capture the checkpoint that existed when this panel's screen was opened.
    // It lets us distinguish a valid resume from a checkpoint left by a
    // different panel selected through Back -> Choose panel.
    val checkpointAtEntry = remember(selectedPanel) {
        InstallationCheckpointRepository.current()
    }
    val matchingCheckpointAtEntry = checkpointAtEntry
        ?.takeIf { selectedPanel != null && it.panel == selectedPanel }
    val panelChangedAfterFailure = checkpointAtEntry != null &&
        selectedPanel != null &&
        checkpointAtEntry.panel != selectedPanel
    var checking by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<InstallationPreflightResult?>(null) }
    var installing by remember { mutableStateOf(false) }
    var confirmInstall by remember { mutableStateOf(false) }
    var confirmSwap by remember { mutableStateOf(false) }
    var creatingSwap by remember { mutableStateOf(false) }
    var swapMessage by remember { mutableStateOf<String?>(null) }
    var installationEvents by remember {
        mutableStateOf<List<InstallationTransactionEvent>>(emptyList())
    }
    var installationSucceeded by remember { mutableStateOf(false) }
    var canResume by remember {
        mutableStateOf(matchingCheckpointAtEntry != null)
    }
    var installedPanelUrl by remember { mutableStateOf<String?>(null) }
    var existingPanelAction by remember { mutableStateOf<ExistingPanelAction?>(null) }
    var liveLogs by remember { mutableStateOf<List<String>>(emptyList()) }
    var liveLogJob by remember { mutableStateOf<Job?>(null) }
    var workflowStarted by remember {
        mutableStateOf(matchingCheckpointAtEntry != null)
    }
    var installationLaunchLocked by remember { mutableStateOf(false) }
    val operationInProgress = checking || installing || creatingSwap || installationLaunchLocked
    val stageButtonsLocked = operationInProgress || workflowStarted
    val scrollState = rememberScrollState()
    val uriHandler = LocalUriHandler.current
    val safeLiveLogText = remember(liveLogs) {
        TerminalLogDisplayPolicy.prepare(liveLogs)
    }

    fun stopLiveLogs() {
        liveLogJob?.cancel()
        liveLogJob = null
    }

    fun startLiveLogs() {
        stopLiveLogs()
        liveLogs = listOf("Opening Ubuntu server terminal...")
        liveLogJob = scope.launch {
            val saved = ServerRepository.getServer()
            val selectedPanel = SetupFlowRepository.current().targetPanel
            val panelLog = when (selectedPanel) {
                PanelType.MARZBAN -> "/var/log/moonvpn-marzban-install.log"
                PanelType.PASARGUARD -> "/var/log/moonvpn-pasarguard-install.log"
                PanelType.THREE_X_UI -> "/var/log/moonvpn-3x-ui-install.log"
                PanelType.HIDDIFY -> "/var/log/moonvpn-hiddify-install.log"
                else -> "/var/log/syslog"
            }
            val server = saved?.let {
                ServerConnectionInfo(
                    host = it.ip,
                    port = it.sshPort,
                    username = it.sshUsername,
                    password = it.sshPassword,
                    domain = it.domain,
                    email = it.sslEmail,
                    panelUsername = it.panelUsername,
                    panelPassword = it.panelPassword
                )
            }
            if (server == null) {
                liveLogs = listOf("Server information is missing; live log stream is unavailable.")
                return@launch
            }
            val executor = SshCommandExecutor()
            while (true) {
                val output = executor.executeDetailedAsRoot(
                    server = server,
                    command = """
                        printf 'ubuntu@%s:%s$ live MoonGate monitor\n' "$(hostname)" "$(pwd)"
                        date '+%Y-%m-%d %H:%M:%S %Z'
                        printf '\n# System\n'
                        uptime 2>/dev/null || true
                        free -h 2>/dev/null | sed -n '1,2p' || true
                        df -h / 2>/dev/null | tail -n 1 || true
                        printf '\n# SSH / web listeners\n'
                        ss -lntp 2>/dev/null | grep -E ':(22|80|443|8000|2053|2087|8443)\b' || true
                        printf '\n# MoonGate installer log: $panelLog\n'
                        if [ -f '$panelLog' ]; then
                          tail -n 80 '$panelLog'
                        else
                          journalctl -n 80 -o short-iso --no-pager 2>/dev/null || tail -n 80 /var/log/syslog 2>/dev/null || true
                        fi
                    """.trimIndent(),
                    timeoutSeconds = 20
                )
                val lines = buildList {
                    if (!output.success) {
                        add("Ubuntu terminal refresh failed: ${output.error ?: output.stderr.ifBlank { "unknown error" }}")
                    }
                    addAll(
                        output.stdout
                            .lineSequence()
                            .map(String::trimEnd)
                            .filter(String::isNotBlank)
                            .toList()
                            .takeLast(80)
                    )
                }
                liveLogs = lines.takeLast(80)
                delay(3_000)
            }
        }
    }

    fun runFreshPreflight() {
        if (operationInProgress) return
        checking = true
        result = null
        existingPanelAction = null
        startLiveLogs()
        scope.launch {
            try {
                result = service.inspect()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                result = InstallationPreflightResult(
                    ready = false,
                    checks = emptyList(),
                    requiresBackupUpload = false,
                    error = error.message?.takeIf(String::isNotBlank)
                        ?: "The safe preflight could not complete. Please retry."
                )
            } finally {
                checking = false
                if (!installing) stopLiveLogs()
            }
        }
    }

    fun startInstallation(resume: Boolean) {
        if (operationInProgress) return
        installationLaunchLocked = true
        val panel = SetupFlowRepository.current().targetPanel
        val server = ServerRepository.getServer()
        if (panel == null || server == null) {
            installationLaunchLocked = false
            return
        }
        if (PanelCatalog.activeEntries.none { it.panel == panel }) {
            installationEvents = installationEvents + InstallationTransactionEvent(
                InstallationTransactionStage.FAILED,
                "This panel is planned for a future update. This testing build enables Marzban, PasarGuard, 3x-ui and Hiddify Manager.",
                false
            )
            installationLaunchLocked = false
            return
        }
        workflowStarted = true
        installing = true
        installationLaunchLocked = false
        installationSucceeded = false
        installedPanelUrl = null
        installationEvents = if (resume) {
            // Keep completed milestones, but do not duplicate old stack traces and
            // failure banners every time a recoverable checkpoint is resumed.
            installationEvents.filter { it.successful == true }
        } else {
            emptyList()
        }
        startLiveLogs()
        scope.launch {
            try {
                if (!resume && existingPanelAction == ExistingPanelAction.REMOVE_PREVIOUS) {
                    val cleanup = ServerCleanupService()
                    installationEvents = installationEvents + InstallationTransactionEvent(
                        InstallationTransactionStage.INSTALL,
                        "Removing the previously detected panel after explicit confirmation…"
                    )
                    val cleaned = runCatching {
                        cleanup.clean(server, cleanup.confirmationPhrase(server))
                    }.getOrElse {
                        ServerCleanupResult(false, "The previous panel could not be removed.", it.message.orEmpty())
                    }
                    installationEvents = installationEvents + InstallationTransactionEvent(
                        InstallationTransactionStage.INSTALL,
                        cleaned.message + cleaned.details.takeIf(String::isNotBlank)?.let { "\n$it" }.orEmpty(),
                        cleaned.success
                    )
                    if (!cleaned.success) {
                        return@launch
                    }
                    InstallationCheckpointRepository.clear()
                    ServerRepository.markCurrentServerClean()
                }
                val transaction = coordinator.install(
                    panel = panel,
                    savedServer = server,
                    resume = resume,
                    onEvent = { event -> installationEvents = installationEvents + event }
                )
                installationSucceeded = transaction.success
                installedPanelUrl = transaction.panelUrl
                canResume = transaction.canResume
            } finally {
                installing = false
            }
        }
    }

    // Selecting another panel invalidates only the old panel's resume state.
    // Immediately perform a new read-only inspection so an existing/partial
    // installation is shown with Remove / Repair / Install alongside choices.
    LaunchedEffect(selectedPanel, panelChangedAfterFailure) {
        if (panelChangedAfterFailure) {
            InstallationCheckpointRepository.discardIfOwnedByDifferentPanel(selectedPanel)
            canResume = false
            workflowStarted = false
            installationSucceeded = false
            installedPanelUrl = null
            installationEvents = emptyList()
            existingPanelAction = null
            runFreshPreflight()
        }
    }

    // Installation and Docker output can be much taller than a phone screen.
    // Keep the newest status visible while still allowing the user to scroll
    // back through every previous message and any final error details.
    LaunchedEffect(installationEvents.size, installing, installationSucceeded) {
        if (installationEvents.isNotEmpty()) {
            delay(100)
            scrollState.animateScrollTo(scrollState.maxValue)
        }
    }

    DisposableEffect(Unit) {
        onDispose { stopLiveLogs() }
    }

    if (confirmInstall) {
        AlertDialog(
            onDismissRequest = { if (!operationInProgress) confirmInstall = false },
            title = {
                Text(
                    localText(
                        fa = "تأیید تغییر سرور",
                        en = "Confirm server changes",
                        ru = "Подтвердите изменения сервера",
                        zh = "确认服务器更改"
                    )
                )
            },
            text = {
                Text(
                    localText(
                        fa = if (existingPanelAction == ExistingPanelAction.REMOVE_PREVIOUS) "پنل قبلی حذف می‌شود و سپس نصب جدید آغاز خواهد شد. این انتخاب را فقط پس از اطمینان تأیید کنید." else "ابتدا Backup ساخته می‌شود، سپس نصب یا تعمیر پنل اجرا و بررسی می‌شود.",
                        en = if (existingPanelAction == ExistingPanelAction.REMOVE_PREVIOUS) "The previous panel will be removed before the new installation. Confirm only if this is intended." else "A backup is created first, then the panel is installed or repaired and verified.",
                        ru = "Сначала создаётся резервная копия, затем запускается официальный установщик и проверка. При ошибке выполняется откат.",
                        zh = "系统会先创建备份，再运行并验证官方安装程序；失败时将执行回滚。"
                    )
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !operationInProgress,
                    onClick = {
                        confirmInstall = false
                        startInstallation(resume = false)
                    }
                ) {
                    Text(localText(fa = "تأیید و نصب", en = "Confirm and install", ru = "Подтвердить", zh = "确认并安装"))
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !operationInProgress,
                    onClick = { confirmInstall = false }
                ) {
                    Text(localText(fa = "لغو", en = "Cancel", ru = "Отмена", zh = "取消"))
                }
            }
        )
    }

    if (confirmSwap && isPlus) {
        val swapGb = result?.recommendedSwapGb ?: 0
        AlertDialog(
            onDismissRequest = { if (!creatingSwap) confirmSwap = false },
            title = {
                Text(localText("حافظه کم است", "Swap is required", "Swap is required", "Swap is required"))
            },
            text = {
                Text(
                    localText(
                        "برای جلوگیری از توقف مرزبان با خطای ۱۳۷، این سرور به $swapGb گیگابایت Swap نیاز دارد. پس از تأیید شما، برنامه Swap را می‌سازد، Swappiness را روی ۱۰ تنظیم می‌کند و هر دو را بررسی می‌کند.",
                        "To prevent Marzban from being terminated with exit code 137, this server needs $swapGb GB of Swap. After approval, MoonGate creates and verifies Swap and sets swappiness to 10.",
                        "This server needs $swapGb GB of verified Swap before Marzban installation.",
                        "This server needs $swapGb GB of verified Swap before Marzban installation."
                    )
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !creatingSwap && swapGb > 0,
                    onClick = {
                        val server = ServerRepository.getServer() ?: return@TextButton
                        creatingSwap = true
                        swapMessage = null
                        scope.launch {
                            val operation = runCatching { swapService.add(server, swapGb) }
                                .getOrElse {
                                    SwapOperationResult(
                                        success = false,
                                        message = "Swap creation failed.",
                                        details = it.message.orEmpty()
                                    )
                                }
                            swapMessage = buildString {
                                append(operation.message)
                                operation.status?.let { status ->
                                    append(" Swappiness: ${status.swappiness}.")
                                }
                                if (operation.details.isNotBlank()) append("\n${operation.details}")
                            }
                            if (operation.success) {
                                result = service.inspect()
                                confirmSwap = false
                                if (result?.recommendedSwapGb == 0) confirmInstall = true
                            }
                            creatingSwap = false
                        }
                    }
                ) {
                    Text(
                        if (creatingSwap) {
                            localText("در حال ساخت و بررسی…", "Creating and verifying…", "Creating…", "Creating…")
                        } else {
                            localText("تأیید و ساخت Swap", "Approve and create Swap", "Create Swap", "Create Swap")
                        }
                    )
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !creatingSwap,
                    onClick = { confirmSwap = false }
                ) {
                    Text(localText("لغو نصب", "Cancel installation", "Cancel", "Cancel"))
                }
            }
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(start = 24.dp, top = 64.dp, end = 24.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.Top
    ) {
        Text(
            text = localText(
                fa = "بررسی آمادگی نصب",
                en = "Installation preflight",
                ru = "Проверка готовности к установке",
                zh = "安装前检查"
            ),
            style = MaterialTheme.typography.headlineSmall
        )
        Text(
            text = localText(
                fa = "این مرحله فقط وضعیت سرور را می‌خواند و هیچ تغییری اعمال نمی‌کند.",
                en = "This step only reads server state and makes no changes.",
                ru = "Этот этап только считывает состояние сервера и ничего не изменяет.",
                zh = "此步骤只读取服务器状态，不会进行任何更改。"
            ),
            modifier = Modifier.padding(top = 8.dp, bottom = 20.dp)
        )
        Text(
            localText(
                "به علت نوسان اینترنت ممکن است ارتباط با سرور چند بار قطع شود. در این حالت دکمه «ادامه از مرحله متوقف‌شده» را بزنید.",
                "Network fluctuations may interrupt the server connection. If that happens, tap Continue from failed step.",
                "Из-за нестабильной сети соединение может прерваться. Продолжите с остановленного шага.",
                "网络波动可能中断服务器连接；请点击从失败步骤继续。"
            ),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(bottom = 16.dp)
        )

        if (checking) {
            CircularProgressIndicator()
        } else if (result?.ready != true) {
            Button(
                onClick = { runFreshPreflight() },
                enabled = !stageButtonsLocked,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    localText(
                        fa = "شروع بررسی امن",
                        en = "Run safe preflight",
                        ru = "Запустить безопасную проверку",
                        zh = "开始安全检查"
                    )
                )
            }
        }

        result?.let { preflight ->
            preflight.checks.forEach { check ->
                Text("• $check", modifier = Modifier.padding(top = 8.dp))
            }
            if (preflight.requiresBackupUpload) {
                Text(
                    text = localText(
                        fa = "برای مهاجرت، بارگذاری و اعتبارسنجی فایل پشتیبان الزامی است.",
                        en = "Migration requires a validated backup upload.",
                        ru = "Для миграции необходимо загрузить и проверить резервную копию.",
                        zh = "迁移需要上传并验证备份文件。"
                    ),
                    modifier = Modifier.padding(top = 12.dp)
                )
            }
            if (preflight.recommendedSwapGb > 0) {
                Text(
                    text = localText(
                        "RAM این سرور برای نصب پایدار مرزبان کافی نیست. پیش از نصب، ${preflight.recommendedSwapGb} گیگابایت Swap فقط با تأیید شما ساخته می‌شود و Swappiness روی ۱۰ تنظیم و بررسی خواهد شد.",
                        "This server needs ${preflight.recommendedSwapGb} GB of verified Swap before Marzban can be installed safely. Swappiness will be set to 10 after your approval.",
                        "This server needs verified Swap before Marzban installation.",
                        "This server needs verified Swap before Marzban installation."
                    ),
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 12.dp)
                )
            }
            swapMessage?.let { message ->
                Text(
                    text = message,
                    color = if (preflight.recommendedSwapGb == 0) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
            val hasExistingInstallation =
                preflight.detectedPanels.isNotEmpty() || preflight.activeWebServices.isNotEmpty()
            if (hasExistingInstallation) {
                val target = SetupFlowRepository.current().targetPanel
                val canRepairSelected = target != null && preflight.detectedPanels.any {
                    it.equals(target.name, ignoreCase = true)
                }
                val canInstallAlongside = preflight.activeWebServices.isEmpty()
                Text(
                    localText(
                        "هشدار: یک پنل یا سرویس وب از قبل روی سرور فعال است. نصب جدید ممکن است پنل قبلی را از دسترس خارج کند.",
                        "Warning: a panel or web service is already active. A new installation may stop the previous panel.",
                        "На сервере уже активна панель или веб-служба.",
                        "服务器上已有面板或 Web 服务。"
                    ),
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 16.dp)
                )
                Button(
                    onClick = {
                        if (isPlus) existingPanelAction = ExistingPanelAction.REMOVE_PREVIOUS
                        else navController.navigate(Routes.PlusBenefits)
                    },
                    enabled = !stageButtonsLocked,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                ) { Text(localText(if (isPlus) "پاک کردن پنل قبلی" else "🔒 پاک کردن پنل قبلی (Plus)", if (isPlus) "Remove previous panel" else "🔒 Remove previous panel (Plus)", "Удалить прежнюю панель", "删除旧面板")) }
                OutlinedButton(
                    onClick = {
                        if (isPlus) existingPanelAction = ExistingPanelAction.REPAIR_AND_KEEP
                        else navController.navigate(Routes.PlusBenefits)
                    },
                    enabled = if (isPlus) canRepairSelected && !stageButtonsLocked else !stageButtonsLocked,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                ) { Text(localText(if (isPlus) "رفع ایراد و نگهداری پنل قبلی" else "🔒 تعمیر پنل قبلی (Plus)", if (isPlus) "Repair and keep the existing panel" else "🔒 Repair existing panel (Plus)", "Исправить и сохранить панель", "修复并保留现有面板")) }
                OutlinedButton(
                    onClick = {
                        if (isPlus) existingPanelAction = ExistingPanelAction.INSTALL_ALONGSIDE
                        else navController.navigate(Routes.PlusBenefits)
                    },
                    enabled = if (isPlus) canInstallAlongside && !stageButtonsLocked else !stageButtonsLocked,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                ) { Text(localText(if (isPlus) "نصب پنل در کنار پنل موجود" else "🔒 نصب کنار پنل موجود (Plus)", if (isPlus) "Install alongside the existing panel" else "🔒 Install alongside (Plus)", "Установить рядом", "与现有面板并行安装")) }
                if (!canRepairSelected) {
                    Text(localText(
                        "تعمیر فقط وقتی فعال است که پنل شناسایی‌شده همان پنل انتخابی باشد.",
                        "Repair is available only when the detected panel matches the selected panel.",
                        "Ремонт доступен только для выбранной панели.",
                        "仅当检测到的面板与所选面板相同时才能修复。"
                    ), style = MaterialTheme.typography.bodySmall)
                }
                if (!canInstallAlongside) {
                    Text(localText(
                        "نصب کنار پنل فعلی به علت اشغال پورت ۸۰ یا ۴۴۳ غیرفعال است تا پنل قبلی خراب نشود.",
                        "Side-by-side installation is disabled because port 80 or 443 is active.",
                        "Параллельная установка отключена из-за портов 80/443.",
                        "由于 80 或 443 端口正在使用，并行安装已禁用。"
                    ), style = MaterialTheme.typography.bodySmall)
                }
                existingPanelAction?.let {
                    Text("Selected action: ${it.name.replace('_', ' ')}", color = MaterialTheme.colorScheme.primary)
                }
            }
            Text(
                text =
                    if (preflight.ready) {
                        localText(
                            fa = "سرور برای مرحله ساخت Backup و نصب آماده است.",
                            en = "The server is ready for backup and installation.",
                            ru = "Сервер готов к резервному копированию и установке.",
                            zh = "服务器已准备好进行备份和安装。"
                        )
                    } else {
                        preflight.error.orEmpty()
                    },
                color =
                    if (preflight.ready) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                modifier = Modifier.padding(top = 16.dp)
            )

            if (preflight.ready) {
                Text(
                    text = localText(
                        fa = "پیشنهاد: برای نصب پایدارتر، بهتر است از سرور خام و تازه استفاده کنید. برنامه‌ها یا پنل‌های قبلی ممکن است با پورت‌ها، سرویس‌ها یا دیتابیس نصب تداخل بسازند و باعث خطا یا توقف نصب شوند.",
                        en = "Recommendation: for a more stable installation, use a fresh bare server when possible. Existing apps or panels can conflict with ports, services, or databases and may cause install failures.",
                        ru = "Рекомендация: по возможности используйте чистый новый сервер. Старые приложения или панели могут конфликтовать с портами, службами или базами данных и вызывать ошибки установки.",
                        zh = "建议：尽量使用全新的空服务器。已有应用或面板可能与端口、服务或数据库冲突，导致安装失败。"
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp)
                )

                val panel = SetupFlowRepository.current().targetPanel
                val adapterAvailable =
                    panel != null &&
                        PanelInstallerRegistry.adapterFor(panel) != null

                OutlinedButton(
                    onClick = {
                        navController.navigate(
                            if (isPlus) Routes.SwapManagement else Routes.PlusBenefits
                        )
                    },
                    enabled = !stageButtonsLocked,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp)
                ) {
                    Text(
                        localText(
                            fa = if (isPlus) "افزودن یا بررسی حافظه Swap" else "🔒 مدیریت Swap (Plus)",
                            en = if (isPlus) "Add or check Swap memory" else "🔒 Manage Swap (Plus)",
                            ru = "Добавить или проверить Swap",
                            zh = "添加或检查交换内存"
                        )
                    )
                }

                Button(
                    onClick = {
                        if (preflight.recommendedSwapGb > 0 && !isPlus) {
                            navController.navigate(Routes.PlusBenefits)
                        } else if (preflight.recommendedSwapGb > 0) confirmSwap = true
                        else confirmInstall = true
                    },
                    enabled = adapterAvailable && !stageButtonsLocked &&
                        (!hasExistingInstallation || existingPanelAction != null),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                ) {
                    Text(
                        if (adapterAvailable) {
                            localText(
                                fa = if (preflight.recommendedSwapGb > 0 && !isPlus) "🔒 برای ساخت Swap، Plus را فعال کنید" else if (preflight.recommendedSwapGb > 0) "ساخت Swap و ادامه نصب" else "ساخت Backup و نصب پنل",
                                en = if (preflight.recommendedSwapGb > 0 && !isPlus) "🔒 Activate Plus to create Swap" else if (preflight.recommendedSwapGb > 0) "Create Swap and continue" else "Back up and install panel",
                                ru = "Создать копию и установить",
                                zh = "备份并安装面板"
                            )
                        } else {
                            localText(
                                fa = "Adapter این پنل هنوز آماده نیست",
                                en = "This panel adapter is not ready",
                                ru = "Адаптер этой панели ещё не готов",
                                zh = "此面板适配器尚未准备好"
                            )
                        }
                    )
                }
            }
        }

        if (installing) {
            Text(
                text = localText(
                    fa = "نصب یا بررسی نهایی هنوز در حال اجراست؛ این صفحه را باز نگه دارید.",
                    en = "Installation or final verification is still running. Keep this screen open.",
                    ru = "Установка или финальная проверка ещё выполняется. Не закрывайте этот экран.",
                    zh = "安装或最终验证仍在进行中，请保持此页面打开。"
                ),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 16.dp)
            )
            CircularProgressIndicator(modifier = Modifier.padding(top = 16.dp))
        }

        if (liveLogs.isNotEmpty()) {
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = localText(
                    fa = "ترمینال زنده Ubuntu",
                    en = "Live Ubuntu terminal",
                    ru = "Live Ubuntu terminal",
                    zh = "Live Ubuntu terminal"
                ),
                style = MaterialTheme.typography.titleMedium
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(260.dp)
                    .padding(top = 8.dp)
                    .background(Color(0xFF101318))
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp)
            ) {
                Text(
                    text = safeLiveLogText,
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFE8EDF6),
                    maxLines = 120,
                    overflow = TextOverflow.Clip
                )
            }
        }

        installationEvents.forEach { event ->
            Text(
                text = "• ${TerminalLogDisplayPolicy.prepare(event.message, maxChars = 6_000, maxLines = 80)}",
                color =
                    when (event.successful) {
                        true -> MaterialTheme.colorScheme.primary
                        false -> MaterialTheme.colorScheme.error
                        null -> MaterialTheme.colorScheme.onSurface
                    },
                modifier = Modifier.padding(top = 8.dp)
            )
        }

        if (canResume && !operationInProgress && !installationSucceeded) {
            Button(
                onClick = { startInstallation(resume = true) },
                enabled = !operationInProgress,
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp)
            ) {
                Text(
                    localText(
                        fa = "ادامه از مرحله متوقف‌شده",
                        en = "Continue from failed step",
                        ru = "Продолжить с остановленного шага",
                        zh = "从中断的步骤继续"
                    )
                )
            }
        }

        if (installationSucceeded) {
            installedPanelUrl?.let { panelUrl ->
                Text(
                    text = localText(
                        fa = "آدرس ورود پنل Plus: $panelUrl",
                        en = "Plus panel address: $panelUrl",
                        ru = "Адрес панели Plus: $panelUrl",
                        zh = "Plus 面板地址：$panelUrl"
                    ),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 16.dp)
                )
                Button(
                    onClick = { uriHandler.openUri(panelUrl) },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                ) {
                    Text(localText("باز کردن پنل", "Open panel", "Открыть панель", "打开面板"))
                }
            }
            Button(
                onClick = { navController.navigate(Routes.DeliveryReport) },
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp)
            ) {
                Text(
                    localText(
                        fa = "ادامه به بررسی و تحویل نهایی",
                        en = "Continue to final verification",
                        ru = "Перейти к финальной проверке",
                        zh = "继续进行最终验证"
                    )
                )
            }
        }

        // Keeps the last status and action comfortably above gesture navigation.
        Spacer(modifier = Modifier.height(32.dp))
    }
        WizardBackButton(
            onBack = navController::popBackStack,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 8.dp, end = 16.dp)
        )
    }
}
