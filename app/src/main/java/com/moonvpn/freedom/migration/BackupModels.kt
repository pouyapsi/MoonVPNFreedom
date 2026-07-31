package com.moonvpn.freedom.migration

import com.moonvpn.freedom.installer.PanelType

enum class BackupKind { SQLITE, SQL, ZIP, TAR_GZIP, JSON, UNKNOWN }

data class BackupInspection(
    val fileName: String,
    val sizeBytes: Long,
    val kind: BackupKind,
    val detectedPanel: PanelType?,
    val valid: Boolean,
    val message: String
)

data class SelectedBackup(
    val contentUri: String,
    val inspection: BackupInspection,
    val remotePath: String? = null
)

object MigrationRepository {
    private var backup: SelectedBackup? = null
    fun current(): SelectedBackup? = backup
    fun select(value: SelectedBackup) { backup = value }
    fun uploaded(remotePath: String) { backup = backup?.copy(remotePath = remotePath) }
    fun clear() { backup = null }
}
