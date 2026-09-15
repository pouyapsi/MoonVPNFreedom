package com.moonvpn.freedom.feature.setup

import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.moonvpn.freedom.data.repository.ServerRepository
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.installer.PanelInstallerRegistry
import com.moonvpn.freedom.migration.BackupInspector
import com.moonvpn.freedom.migration.BackupInspection
import com.moonvpn.freedom.migration.BackupKind
import com.moonvpn.freedom.migration.MigrationCatalog
import com.moonvpn.freedom.migration.MigrationBackupUploadService
import com.moonvpn.freedom.migration.MigrationInput
import com.moonvpn.freedom.migration.MigrationRepository
import com.moonvpn.freedom.migration.SelectedBackup
import com.moonvpn.freedom.navigation.Routes
import com.moonvpn.freedom.ui.components.WizardBackButton
import kotlinx.coroutines.launch

@Composable
fun BackupUploadScreen(navController: NavController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val flow = SetupFlowRepository.current()
    val source = flow.sourcePanel
    val target = flow.targetPanel
    val route = if (source != null && target != null) MigrationCatalog.route(source, target) else null
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var validSelection by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val resolver = context.contentResolver
        var name = "backup"
        var size = -1L
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                name = cursor.getString(0) ?: name
                size = cursor.getLong(1)
            }
        }
        val inspection = resolver.openInputStream(uri)?.use {
            BackupInspector.inspect(name, size, it)
        }
        if (inspection == null) {
            message = "فایل قابل خواندن نیست."
            validSelection = false
        } else {
            val panelMatches = inspection.detectedPanel == null || inspection.detectedPanel == source
            validSelection = false
            message = if (!panelMatches) {
                "این Backup متعلق به ${inspection.detectedPanel} است، نه $source."
            } else if (!inspection.valid || inspection.kind !in setOf(BackupKind.SQLITE, BackupKind.TAR_GZIP)) {
                inspection.message
            } else {
                "Backup معتبر است؛ در حال انتقال امن به سرور…"
            }
            if (inspection.valid && panelMatches &&
                inspection.kind in setOf(BackupKind.SQLITE, BackupKind.TAR_GZIP)
            ) {
                busy = true
                scope.launch {
                    val saved = ServerRepository.getServer()
                    runCatching {
                        requireNotNull(saved) { "ابتدا اطلاعات سرور را ذخیره کنید." }
                        val connection = ServerConnectionInfo(
                            saved.ip, saved.sshPort, saved.sshUsername, saved.sshPassword,
                            saved.domain, saved.sslEmail, saved.panelUsername, saved.panelPassword
                        )
                        val remote = resolver.openInputStream(uri)?.use { stream ->
                            MigrationBackupUploadService().upload(connection, stream, inspection.kind)
                        } ?: error("فایل Backup قابل خواندن نیست.")
                        MigrationRepository.select(
                            SelectedBackup(uri.toString(), inspection, remotePath = remote)
                        )
                        remote
                    }.onSuccess { remote ->
                        validSelection = true
                        message = "Backup اعتبارسنجی و روی سرور محافظت شد: $remote"
                    }.onFailure { error ->
                        validSelection = false
                        message = error.message ?: "انتقال Backup ناموفق بود."
                    }
                    busy = false
                }
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        WizardBackButton(navController::popBackStack)
        Text("Backup مهاجرت", style = MaterialTheme.typography.headlineSmall)
        Text("${source?.displayName()} → ${target?.displayName()}")
        Text(route?.description ?: "مسیر مهاجرت پشتیبانی نمی‌شود.")

        if (route?.input == MigrationInput.BACKUP_FILE) {
            Button(
                onClick = { picker.launch(arrayOf(
                    "application/zip", "application/gzip", "application/json",
                    "application/octet-stream", "application/sql"
                )) },
                modifier = Modifier.fillMaxWidth()
            ) { Text("انتخاب و اعتبارسنجی فایل Backup") }

            OutlinedButton(
                enabled = !busy && source != null,
                onClick = {
                    val server = ServerRepository.getServer() ?: return@OutlinedButton
                    val adapter = PanelInstallerRegistry.adapterFor(source ?: return@OutlinedButton)
                        ?: return@OutlinedButton
                    busy = true
                    scope.launch {
                        runCatching { adapter.createBackup(
                            com.moonvpn.freedom.data.server.ServerConnectionInfo(
                                server.ip, server.sshPort, server.sshUsername,
                                server.sshPassword, server.domain, server.sslEmail
                            )
                        ) }.onSuccess {
                            if (it.exists) {
                                val remotePath = checkNotNull(it.remoteArchive)
                                MigrationRepository.select(
                                    SelectedBackup(
                                        contentUri = "",
                                        inspection = BackupInspection(
                                            fileName = remotePath.substringAfterLast('/'),
                                            sizeBytes = -1,
                                            kind = BackupKind.TAR_GZIP,
                                            detectedPanel = source,
                                            valid = true,
                                            message = "Server-side backup"
                                        ),
                                        remotePath = remotePath
                                    )
                                )
                                validSelection = true
                                message = "Backup مستقیم ساخته شد: $remotePath"
                            } else {
                                validSelection = false
                                message = "نصب قبلی روی سرور پیدا نشد."
                            }
                        }.onFailure { message = it.message }
                        busy = false
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("ساخت Backup مستقیم از سرور مبدأ") }
        } else {
            Text("این مسیر از API زنده پنل مبدأ استفاده می‌کند و فایل Backup لازم ندارد.")
            validSelection = route?.automated == true
        }
        if (busy) CircularProgressIndicator()
        message?.let { Text(it, color = if (validSelection) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.error) }
        Button(
            enabled = validSelection,
            onClick = { navController.navigate(Routes.SetupReview) },
            modifier = Modifier.fillMaxWidth()
        ) { Text("ادامه مهاجرت") }
    }
}
