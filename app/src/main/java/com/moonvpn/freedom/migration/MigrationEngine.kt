package com.moonvpn.freedom.migration

import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.installer.PanelOperationResult
import com.moonvpn.freedom.installer.PanelType

class MigrationEngine(
    private val executor: SshCommandExecutor = SshCommandExecutor()
) {
    suspend fun migrate(
        source: PanelType,
        target: PanelType,
        server: ServerConnectionInfo,
        backup: SelectedBackup?
    ): PanelOperationResult {
        val route = MigrationCatalog.route(source, target)
            ?: return PanelOperationResult(false, "This migration route is not officially supported.")
        if (!route.automated) {
            return PanelOperationResult(false, "This official route requires a manual restore in the panel.")
        }
        if (route.input == MigrationInput.LIVE_API) {
            return PanelOperationResult(
                false,
                "Live API migration requires a destination API token before execution."
            )
        }
        if (source == PanelType.MARZBAN && target == PanelType.PASARGUARD) {
            val selected = backup
                ?: return PanelOperationResult(false, "A validated Marzban backup is required.")
            if (!selected.inspection.valid || selected.inspection.detectedPanel != PanelType.MARZBAN) {
                return PanelOperationResult(false, "Backup validation or source-panel check failed.")
            }
            val remote = selected.remotePath
                ?: return PanelOperationResult(false, "Backup must be uploaded to the server first.")
            if (!remote.matches(Regex("^/var/backups/moonvpn/[A-Za-z0-9._/-]+$"))) {
                return PanelOperationResult(false, "Remote backup path failed validation.")
            }
            if (selected.inspection.kind != BackupKind.SQLITE) {
                return PanelOperationResult(
                    false,
                    "Automated Marzban to PasarGuard import currently requires the SQLite database file."
                )
            }
            val result = executor.executeDetailed(
                server,
                """
                    set -eu
                    test -f "$remote"
                    test -d /var/lib/pasarguard
                    test "$(head -c 16 "$remote")" = "SQLite format 3"
                    if command -v pasarguard >/dev/null 2>&1; then pasarguard down || true; fi
                    if [ -f /var/lib/pasarguard/db.sqlite3 ]; then
                      cp -a /var/lib/pasarguard/db.sqlite3 \
                        /var/backups/moonvpn/pasarguard-before-migration.sqlite3
                    fi
                    install -m 600 "$remote" /var/lib/pasarguard/db.sqlite3
                    pasarguard restart
                    pasarguard status
                """.trimIndent(),
                timeoutSeconds = 300
            )
            return PanelOperationResult(
                result.success,
                if (result.success) "Marzban database migrated to PasarGuard."
                else "Migration failed; destination pre-migration backup was preserved.",
                result.error ?: result.stderr
            )
        }
        return PanelOperationResult(false, "No executable implementation exists for this route.")
    }
}
