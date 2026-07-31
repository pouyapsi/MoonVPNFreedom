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
        val result = executor.executeDetailedAsRoot(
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
        val result = executor.executeDetailedAsRoot(
            server = server,
            command = """
                set -eu
                log=/var/log/moonvpn-marzban-install.log
                setsid bash -c "${'$'}(curl -fsSL https://github.com/Gozargah/Marzban-scripts/raw/master/marzban.sh)" @ install >"${'$'}log" 2>&1 &
                installer_pid=${'$'}!
                for attempt in ${'$'}(seq 1 180); do
                  if command -v marzban >/dev/null 2>&1 &&
                     test -f /opt/marzban/.env &&
                     docker inspect -f '{{.State.Running}}' marzban-marzban-1 2>/dev/null | grep -qx true; then
                    kill -TERM -- -"${'$'}installer_pid" 2>/dev/null || true
                    wait "${'$'}installer_pid" 2>/dev/null || true
                    exit 0
                  fi
                  if ! kill -0 "${'$'}installer_pid" 2>/dev/null; then
                    wait "${'$'}installer_pid"
                    exit ${'$'}?
                  fi
                  sleep 5
                done
                kill -TERM -- -"${'$'}installer_pid" 2>/dev/null || true
                echo "Marzban installation timed out; see ${'$'}log" >&2
                exit 1
            """.trimIndent(),
            timeoutSeconds = 930
        )

        if (!result.success) {
            return PanelOperationResult(
                success = false,
                message = "Marzban installation failed.",
                details = result.error ?: result.stderr
            )
        }

        val panelUsername = server.panelUsername
        val panelPassword = server.panelPassword
        val adminResult =
            if (!panelUsername.isNullOrBlank() && !panelPassword.isNullOrBlank()) {
                executor.executeDetailedAsRoot(
                    server = server,
                    command = """
                        set -eu
                        IFS= read -r panel_username
                        IFS= read -r MARZBAN_ADMIN_PASSWORD
                        export MARZBAN_ADMIN_PASSWORD
                        docker exec -e MARZBAN_ADMIN_PASSWORD marzban-marzban-1 \
                          marzban-cli admin create \
                          --username "${'$'}panel_username" \
                          --sudo \
                          --telegram-id "" \
                          --discord-webhook ""
                    """.trimIndent(),
                    standardInput = "$panelUsername\n$panelPassword\n"
                )
            } else {
                null
            }

        return PanelOperationResult(
            success = adminResult?.success ?: true,
            message =
                if (adminResult == null) {
                    "Official Marzban installer completed; panel credentials were not provided."
                } else if (adminResult.success) {
                    "Official Marzban installer completed and the panel administrator was created."
                } else {
                    "Marzban was installed, but panel administrator creation failed."
                },
            details = adminResult?.let { it.error ?: it.stderr } ?: ""
        )
    }

    override suspend fun verify(
        server: ServerConnectionInfo
    ): PanelOperationResult {
        val result = executor.executeDetailedAsRoot(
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

        val result = executor.executeDetailedAsRoot(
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
