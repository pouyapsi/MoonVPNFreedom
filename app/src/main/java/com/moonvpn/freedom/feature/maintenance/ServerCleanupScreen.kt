package com.moonvpn.freedom.feature.maintenance

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.moonvpn.freedom.data.license.LicenseRepository
import com.moonvpn.freedom.data.repository.ServerRepository
import com.moonvpn.freedom.localization.localText
import com.moonvpn.freedom.maintenance.ServerCleanupService
import com.moonvpn.freedom.maintenance.ServerCleanupResult
import com.moonvpn.freedom.installer.InstallationCheckpointRepository
import com.moonvpn.freedom.ui.components.WizardBackButton
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException

@Composable
fun ServerCleanupScreen(onBack: () -> Unit) {
    val server = ServerRepository.getServer()
    val service = remember { ServerCleanupService() }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var understood by remember { mutableStateOf(false) }
    var phrase by remember { mutableStateOf("") }
    var confirmDialog by remember { mutableStateOf(false) }
    var running by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<ServerCleanupResult?>(null) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .navigationBarsPadding().padding(24.dp),
        Arrangement.spacedBy(12.dp)
    ) {
        WizardBackButton(onBack)
        Text(localText("پاک‌سازی سرور", "Clean server", "Очистка сервера", "清理服务器"),
            style = MaterialTheme.typography.headlineSmall)
        Text(localText(
            "هشدار: پنل‌ها، کاربران، کانفیگ‌ها و دیتابیس‌های شناخته‌شده برای همیشه حذف می‌شوند. سیستم‌عامل، SSH، شبکه و فایل‌های شخصی خارج از مسیر پنل‌ها حفظ می‌شوند.",
            "Warning: known panels, users, configurations and databases will be permanently deleted. The OS, SSH, network and unrelated personal files are preserved.",
            "Внимание: панели, пользователи, конфигурации и базы данных будут удалены безвозвратно. ОС, SSH, сеть и посторонние файлы сохраняются.",
            "警告：已知面板、用户、配置和数据库将被永久删除；操作系统、SSH、网络及无关文件会保留。"
        ), color = MaterialTheme.colorScheme.error)
        if (!LicenseRepository.isPlus()) {
            Text(localText("این قابلیت فقط برای Plus فعال است.", "This feature requires Plus.", "Требуется Plus.", "此功能需要 Plus。"))
            return@Column
        }
        if (server == null) {
            Text(localText("ابتدا سرور را اضافه کنید.", "Add a server first.", "Сначала добавьте сервер.", "请先添加服务器。"))
            return@Column
        }
        Text(localText("برای تأیید دقیقاً بنویسید:", "Type exactly to confirm:", "Введите для подтверждения:", "请输入以下内容确认："))
        Text(service.confirmationPhrase(server), style = MaterialTheme.typography.titleMedium)
        OutlinedButton(
            onClick = {
                clipboard.setText(AnnotatedString(service.confirmationPhrase(server)))
                phrase = service.confirmationPhrase(server)
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(localText("کپی متن تأیید", "Copy confirmation text", "Копировать текст подтверждения", "复制确认文本"))
        }
        OutlinedTextField(phrase, { phrase = it }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        androidx.compose.foundation.layout.Row {
            Checkbox(understood, { understood = it })
            Text(localText("می‌دانم این عملیات برگشت‌ناپذیر است.", "I understand this cannot be undone.", "Я понимаю, что это необратимо.", "我了解此操作不可撤销。"))
        }
        Button(
            onClick = { confirmDialog = true },
            enabled = understood && phrase == service.confirmationPhrase(server) && !running,
            modifier = Modifier.fillMaxWidth()
        ) { Text(localText("پاک‌سازی برنامه‌های سرور", "Remove server applications", "Удалить приложения", "删除服务器应用")) }
        result?.let { cleanup ->
            Text(
                cleanup.message,
                color = if (cleanup.success) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.error
            )
            cleanup.details.takeIf(String::isNotBlank)?.let { details ->
                Text(details, color = if (cleanup.success) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.error)
            }
        }
    }
    if (confirmDialog && server != null) {
        AlertDialog(
            onDismissRequest = { confirmDialog = false },
            title = { Text(localText("تأیید نهایی", "Final confirmation", "Последнее подтверждение", "最终确认")) },
            text = { Text(localText("پس از این مرحله اطلاعات پنل‌ها قابل بازیابی نیست.", "Panel data cannot be recovered after this step.", "После этого данные панелей восстановить нельзя.", "此后面板数据无法恢复。")) },
            confirmButton = { TextButton(onClick = {
                confirmDialog = false; running = true
                scope.launch {
                    try {
                        val response = service.clean(server, phrase)
                        result = response
                        if (response.success) {
                            InstallationCheckpointRepository.clear()
                            ServerRepository.markCurrentServerClean()
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Throwable) {
                        result = ServerCleanupResult(
                            false,
                            localText(
                                "پاک‌سازی اجرا نشد.",
                                "Cleanup did not run.",
                                "Очистка не выполнена.",
                                "清理未执行。"
                            ),
                            error.message.orEmpty()
                        )
                    } finally {
                        running = false
                    }
                }
            }) { Text(localText("حذف قطعی", "Delete permanently", "Удалить навсегда", "永久删除")) } },
            dismissButton = { TextButton(onClick = { confirmDialog = false }) { Text(localText("لغو", "Cancel", "Отмена", "取消")) } }
        )
    }
}
