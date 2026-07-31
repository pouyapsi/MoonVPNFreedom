package com.moonvpn.freedom.installer

import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.server.ServerConnectionInfo

class MarzbanInstallerAdapter(
    private val executor: SshCommandExecutor = SshCommandExecutor()
) : PanelInstallerAdapter {

    override val panel: PanelType = PanelType.MARZBAN

    override suspend fun createBackup(
        server: ServerConnectionInfo
    ): PanelBackup {
        val result = executor.executeDetailed(
            server = server,
            command = """
                set -eu
                backup_dir=/var/backups/moonvpn
                mkdir -p "${'$'}backup_dir"
                stamp=${'$'}(date -u +%Y%m%dT%H%M%SZ)
                archive="${'$'}backup_dir/marzban-${'$'}stamp.tar.gz"
                paths=""
                [ -d /opt/marzban ] && paths="${'$'}paths opt/marzban"
                [ -d /var/lib/marzban ] && paths="${'$'}paths var/lib/marzban"
                if [ -z "${'$'}paths" ]; then
                  echo NONE
                else
                  tar -C / -czf "${'$'}archive" ${'$'}paths
                  chmod 600 "${'$'}archive"
                  echo "${'$'}archive"
                fi
            """.trimIndent()
        )

        check(result.success) {
            result.error ?: result.stderr.ifBlank {
                "Could not create the Marzban backup."
            }
        }

        val archive = result.stdout.lineSequence()
            .map(String::trim)
            .lastOrNull { it == "NONE" || it.startsWith("/var/backups/moonvpn/") }

        return PanelBackup(
            remoteArchive = archive?.takeUnless { it == "NONE" }
        )
    }

    override suspend fun install(
        server: ServerConnectionInfo
    ): PanelOperationResult {
        val result = executor.executeDetailed(
            server = server,
            command = """
                set -eu
                sudo bash -c "${'$'}(curl -fsSL https://github.com/Gozargah/Marzban-scripts/raw/master/marzban.sh)" @ install
            """.trimIndent()
        )

        return PanelOperationResult(
            success = result.success,
            message =
                if (result.success) {
                    "Official Marzban installer completed."
                } else {
                    "Marzban installation failed."
                },
            details = result.error ?: result.stderr
        )
    }

    override suspend fun verify(
        server: ServerConnectionInfo
    ): PanelOperationResult {
        val result = executor.executeDetailed(
            server = server,
            command = """
                set -eu
                command -v marzban >/dev/null
                test -f /opt/marzban/.env
                test -d /var/lib/marzban
                marzban status
            """.trimIndent()
        )

        return PanelOperationResult(
            success = result.success,
            message =
                if (result.success) {
                    "Marzban files and service status were verified."
                } else {
                    "Marzban verification failed."
                },
            details = result.error ?: result.stderr
        )
    }

    override suspend fun rollback(
        server: ServerConnectionInfo,
        backup: PanelBackup
    ): PanelOperationResult {
        val archive = backup.remoteArchive
            ?: return PanelOperationResult(
                success = false,
                message = "No previous installation existed; automatic rollback was skipped."
            )

        if (!archive.matches(
                Regex("^/var/backups/moonvpn/marzban-[0-9]{8}T[0-9]{6}Z\\.tar\\.gz$")
            )
        ) {
            return PanelOperationResult(
                success = false,
                message = "Backup archive path failed validation."
            )
        }

        val result = executor.executeDetailed(
            server = server,
            command = """
                set -eu
                test -f "$archive"
                tar -C / -xzf "$archive"
                if command -v marzban >/dev/null 2>&1; then
                  marzban restart || true
                fi
            """.trimIndent()
        )

        return PanelOperationResult(
            success = result.success,
            message =
                if (result.success) {
                    "Previous Marzban files were restored."
                } else {
                    "Automatic rollback failed; the backup was preserved at $archive."
                },
            details = result.error ?: result.stderr
        )
    }
}
