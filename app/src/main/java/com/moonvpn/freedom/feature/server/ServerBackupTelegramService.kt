package com.moonvpn.freedom.feature.server

import com.moonvpn.freedom.data.model.ServerInfo
import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class ServerBackupTelegramResult(
    val success: Boolean,
    val message: String
)

/** Sends an export to the optional backup bot configured during server setup. */
internal class ServerBackupTelegramService(
    private val executor: SshCommandExecutor = SshCommandExecutor()
) {
    suspend fun send(server: ServerInfo): ServerBackupTelegramResult = withContext(Dispatchers.IO) {
        val (token, chatId) = configuredBackupBot(server)
        if (!TOKEN_PATTERN.matches(token) || !CHAT_ID_PATTERN.matches(chatId)) {
            return@withContext ServerBackupTelegramResult(
                false,
                "Configure the backup Bot Token and numeric administrator ID in this server's initial information first."
            )
        }

        val connection = server.toConnectionInfo()
        val id = UUID.randomUUID().toString()
        val remoteDirectory = "/tmp/moongate-export-$id"
        val remoteArchive = "/tmp/moongate-server-backup-$id.tar.gz"
        try {
            val prepared = executor.executeDetailedAsRoot(
                connection,
                ServerBackupDownloadService(executor).backupCommand(remoteDirectory, remoteArchive),
                timeoutSeconds = 600
            )
            if (!prepared.success || "MOON_BACKUP_READY=$remoteArchive" !in prepared.stdout) {
                return@withContext ServerBackupTelegramResult(
                    false,
                    prepared.error ?: prepared.stderr.ifBlank {
                        "The server backup could not be created."
                    }
                )
            }

            val uploaded = executor.executeDetailedAsRoot(
                connection,
                telegramUploadCommand(remoteArchive),
                timeoutSeconds = 1_800,
                standardInput = "$token\n$chatId\n"
            )
            if (uploaded.success && "MOON_BACKUP_TELEGRAM_SENT=1" in uploaded.stdout) {
                ServerBackupTelegramResult(
                    true,
                    "The backup was sent to the backup bot configured during installation."
                )
            } else {
                ServerBackupTelegramResult(
                    false,
                    uploaded.error ?: uploaded.stderr.ifBlank {
                        "Telegram did not confirm receipt of the server backup."
                    }
                )
            }
        } finally {
            executor.executeDetailedAsRoot(
                connection,
                "rm -rf '$remoteDirectory' '$remoteArchive'",
                timeoutSeconds = 30
            )
        }
    }

    internal fun telegramUploadCommand(remoteArchive: String): String = """
        set -euo pipefail
        umask 077
        archive='$remoteArchive'
        test -s "${'$'}archive"
        IFS= read -r bot_token
        IFS= read -r chat_id
        [[ "${'$'}bot_token" =~ ^[0-9]+:[A-Za-z0-9_-]{20,}${'$'} ]] || {
          echo 'The configured backup bot token is invalid.' >&2
          exit 2
        }
        [[ "${'$'}chat_id" =~ ^-?[0-9]+${'$'} ]] || {
          echo 'The configured backup Telegram Chat ID is invalid.' >&2
          exit 2
        }

        archive_size=${'$'}(stat -c %s "${'$'}archive")
        max_part_size=47185920
        max_total_size=943718400
        [ "${'$'}archive_size" -le "${'$'}max_total_size" ] || {
          echo 'The backup is too large for safe Telegram delivery.' >&2
          exit 3
        }
        work=${'$'}(mktemp -d /tmp/moongate-telegram-backup-XXXXXXXX)
        response="${'$'}work/response.json"
        cleanup() { rm -rf "${'$'}work"; }
        trap cleanup EXIT

        if [ "${'$'}archive_size" -le "${'$'}max_part_size" ]; then
          set -- "${'$'}archive"
        else
          split -b "${'$'}max_part_size" -d -a 3 \
            "${'$'}archive" "${'$'}work/MoonGate-backup.tar.gz.part-"
          set -- "${'$'}work"/MoonGate-backup.tar.gz.part-*
        fi
        part_count=${'$'}#
        [ "${'$'}part_count" -le 20 ] || {
          echo 'The backup requires too many Telegram parts.' >&2
          exit 3
        }

        part_number=0
        for part in "${'$'}@"; do
          part_number=${'$'}((part_number + 1))
          config="${'$'}work/curl-${'$'}part_number.conf"
          {
            printf 'silent\nshow-error\nfail-with-body\n'
            printf 'connect-timeout = 20\nmax-time = 1200\n'
            printf 'url = "https://api.telegram.org/bot%s/sendDocument"\n' "${'$'}bot_token"
            printf 'form = "chat_id=%s"\n' "${'$'}chat_id"
            printf 'form = "document=@%s;type=application/gzip"\n' "${'$'}part"
            printf 'form = "caption=MoonGate server backup - part %s of %s"\n' \
              "${'$'}part_number" "${'$'}part_count"
          } > "${'$'}config"
          chmod 600 "${'$'}config"
          : > "${'$'}response"
          curl --config "${'$'}config" --output "${'$'}response"
          python3 - "${'$'}response" <<'PY_TELEGRAM_RESPONSE'
        import json, pathlib, sys
        result = json.loads(pathlib.Path(sys.argv[1]).read_text(encoding="utf-8"))
        if result.get("ok") is not True:
            description = str(result.get("description") or "Telegram rejected the backup")
            raise RuntimeError(description[:240])
        PY_TELEGRAM_RESPONSE
          rm -f "${'$'}config" "${'$'}response"
        done
        printf 'MOON_BACKUP_TELEGRAM_SENT=1\n'
    """.trimIndent()

    private fun ServerInfo.toConnectionInfo() = ServerConnectionInfo(
        host = ip,
        port = sshPort,
        username = sshUsername,
        password = sshPassword
    )

    internal fun configuredBackupBot(server: ServerInfo): Pair<String, String> =
        server.marzbanTelegramBotToken.trim() to server.ownerTelegramId.trim()

    private companion object {
        val TOKEN_PATTERN = Regex("^[0-9]+:[A-Za-z0-9_-]{20,}${'$'}")
        val CHAT_ID_PATTERN = Regex("^-?[0-9]+${'$'}")
    }
}
