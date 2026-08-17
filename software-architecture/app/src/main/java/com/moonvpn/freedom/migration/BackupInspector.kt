package com.moonvpn.freedom.migration

import com.moonvpn.freedom.installer.PanelType
import java.io.InputStream

object BackupInspector {
    const val MAX_SIZE_BYTES = 250L * 1024 * 1024

    fun inspect(fileName: String, sizeBytes: Long, input: InputStream): BackupInspection {
        if (sizeBytes <= 0 || sizeBytes > MAX_SIZE_BYTES) {
            return BackupInspection(fileName, sizeBytes, BackupKind.UNKNOWN, null, false,
                "Backup must be between 1 byte and 250 MB.")
        }
        val header = ByteArray(32)
        val count = input.read(header).coerceAtLeast(0)
        val lower = fileName.lowercase()
        val textHeader = String(header, 0, count)
        val kind = when {
            textHeader.startsWith("SQLite format 3\u0000") -> BackupKind.SQLITE
            count >= 2 && header[0] == 0x50.toByte() && header[1] == 0x4b.toByte() -> BackupKind.ZIP
            count >= 2 && header[0] == 0x1f.toByte() && header[1] == 0x8b.toByte() -> BackupKind.TAR_GZIP
            lower.endsWith(".sql") -> BackupKind.SQL
            lower.endsWith(".json") && textHeader.trimStart().firstOrNull() in setOf('{', '[') ->
                BackupKind.JSON
            else -> BackupKind.UNKNOWN
        }
        val panel = when {
            "hiddify" in lower -> PanelType.HIDDIFY
            "pasarguard" in lower -> PanelType.PASARGUARD
            "marzneshin" in lower -> PanelType.MARZNESHIN
            "marzban" in lower || kind == BackupKind.SQLITE -> PanelType.MARZBAN
            "remnawave" in lower -> PanelType.REMNAWAVE
            "3x-ui" in lower || "x-ui" in lower -> PanelType.THREE_X_UI
            else -> null
        }
        return BackupInspection(
            fileName, sizeBytes, kind, panel, kind != BackupKind.UNKNOWN,
            if (kind == BackupKind.UNKNOWN) "Unsupported or invalid backup format."
            else "Backup signature is valid; compatibility is checked before import."
        )
    }
}
