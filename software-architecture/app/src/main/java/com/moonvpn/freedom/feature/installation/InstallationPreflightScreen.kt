package com.moonvpn.freedom.feature.installation

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.moonvpn.freedom.installer.InstallationPreflightResult
import com.moonvpn.freedom.installer.InstallationPreflightService
import com.moonvpn.freedom.installer.InstallationTransactionEvent
import com.moonvpn.freedom.installer.InstallationCheckpointRepository
import com.moonvpn.freedom.installer.PanelInstallationCoordinator
import com.moonvpn.freedom.installer.PanelInstallerRegistry
import com.moonvpn.freedom.data.repository.ServerRepository
import com.moonvpn.freedom.feature.setup.SetupFlowRepository
import com.moonvpn.freedom.localization.localText
import com.moonvpn.freedom.ui.components.WizardBackButton
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import com.moonvpn.freedom.navigation.Routes

@Composable
fun InstallationPreflightScreen(navController: NavController) {
    val service = remember { InstallationPreflightService() }
    val coordinator = remember { PanelInstallationCoordinator() }
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<InstallationPreflightResult?>(null) }
    var installing by remember { mutableStateOf(false) }
    var confirmInstall by remember { mutableStateOf(false) }
    var installationEvents by remember {
        mutableStateOf<List<InstallationTransactionEvent>>(emptyList())
    }
    var installationSucceeded by remember { mutableStateOf(false) }
    var canResume by remember {
        mutableStateOf(InstallationCheckpointRepository.current() != null)
    }
    var installedPanelUrl by remember { mutableStateOf<String?>(null) }
    val scrollState = rememberScrollState()
    val uriHandler = LocalUriHandler.current

    fun startInstallation(resume: Boolean) {
        val panel = SetupFlowRepository.current().targetPanel
        val server = ServerRepository.getServer()
        if (panel == null || server == null) return
        installing = true
        installationSucceeded = false
        installedPanelUrl = null
        installationEvents = if (resume) {
            // Keep completed milestones, but do not duplicate old stack traces and
            // failure banners every time a recoverable checkpoint is resumed.
            installationEvents.filter { it.successful == true }
        } else {
            emptyList()
        }
        scope.launch {
            val transaction = coordinator.install(
                panel = panel,
                savedServer = server,
                resume = resume,
                onEvent = { event -> installationEvents = installationEvents + event }
            )
            installationSucceeded = transaction.success
            installedPanelUrl = transaction.panelUrl
            canResume = transaction.canResume
            installing = false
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

    if (confirmInstall) {
        AlertDialog(
            onDismissRequest = { confirmInstall = false },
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
                        fa = "ابتدا Backup ساخته می‌شود، سپس نصب رسمی اجرا و نتیجه بررسی می‌شود. در صورت شکست، بازیابی خودکار انجام خواهد شد.",
                        en = "A backup is created first, then the official installer runs and is verified. Failure triggers rollback.",
                        ru = "Сначала создаётся резервная копия, затем запускается официальный установщик и проверка. При ошибке выполняется откат.",
                        zh = "系统会先创建备份，再运行并验证官方安装程序；失败时将执行回滚。"
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmInstall = false
                        startInstallation(resume = false)
                    }
                ) {
                    Text(localText(fa = "تأیید و نصب", en = "Confirm and install", ru = "Подтвердить", zh = "确认并安装"))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmInstall = false }) {
                    Text(localText(fa = "لغو", en = "Cancel", ru = "Отмена", zh = "取消"))
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(24.dp),
        verticalArrangement = Arrangement.Top
    ) {
        WizardBackButton(navController::popBackStack)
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

        if (checking) {
            CircularProgressIndicator()
        } else if (result?.ready != true) {
            Button(
                onClick = {
                    checking = true
                    result = null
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
                        }
                    }
                },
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
                val panel = SetupFlowRepository.current().targetPanel
                val adapterAvailable =
                    panel != null &&
                        PanelInstallerRegistry.adapterFor(panel) != null

                Button(
                    onClick = { confirmInstall = true },
                    enabled = adapterAvailable && !installing,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp)
                ) {
                    Text(
                        if (adapterAvailable) {
                            localText(
                                fa = "ساخت Backup و نصب پنل",
                                en = "Back up and install panel",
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

        installationEvents.forEach { event ->
            Text(
                text = "• ${event.message}",
                color =
                    when (event.successful) {
                        true -> MaterialTheme.colorScheme.primary
                        false -> MaterialTheme.colorScheme.error
                        null -> MaterialTheme.colorScheme.onSurface
                    },
                modifier = Modifier.padding(top = 8.dp)
            )
        }

        if (canResume && !installing && !installationSucceeded) {
            Button(
                onClick = { startInstallation(resume = true) },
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
}
