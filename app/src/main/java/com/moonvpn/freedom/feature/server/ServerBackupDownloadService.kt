package com.moonvpn.freedom.feature.server

import android.content.Context
import android.net.Uri
import com.jcraft.jsch.ChannelSftp
import com.moonvpn.freedom.data.model.ServerInfo
import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.data.ssh.SshSessionPool
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class ServerBackupDownloadResult(
    val success: Boolean,
    val message: String,
    val bytesWritten: Long = 0
)

/** Creates a read-only export archive and streams it to a user-selected document. */
internal class ServerBackupDownloadService(
    private val executor: SshCommandExecutor = SshCommandExecutor()
) {
    suspend fun download(
        context: Context,
        server: ServerInfo,
        destination: Uri
    ): ServerBackupDownloadResult = withContext(Dispatchers.IO) {
        val connection = server.toConnectionInfo()
        val id = UUID.randomUUID().toString()
        val remoteDirectory = "/tmp/moongate-export-$id"
        val remoteArchive = "/tmp/moongate-server-backup-$id.tar.gz"
        val prepared = executor.executeDetailedAsRoot(
            connection,
            backupCommand(remoteDirectory, remoteArchive),
            timeoutSeconds = 600
        )
        if (!prepared.success || "MOON_BACKUP_READY=$remoteArchive" !in prepared.stdout) {
            executor.executeDetailedAsRoot(
                connection,
                "rm -rf '$remoteDirectory' '$remoteArchive'",
                timeoutSeconds = 30
            )
            return@withContext ServerBackupDownloadResult(
                false,
                prepared.error ?: prepared.stderr.ifBlank { "The server backup could not be created." }
            )
        }

        var channel: ChannelSftp? = null
        try {
            val output = context.contentResolver.openOutputStream(destination, "w")
                ?: error("The selected destination could not be opened.")
            output.use { destinationStream ->
                val session = SshSessionPool.getOrConnect(
                    username = connection.username,
                    password = connection.password,
                    host = connection.host,
                    port = connection.port,
                    timeoutMillis = 30_000
                )
                channel = session.openChannel("sftp") as ChannelSftp
                channel?.connect(30_000)
                channel?.get(remoteArchive, destinationStream)
            }
            val size = context.contentResolver.openAssetFileDescriptor(destination, "r")
                ?.use { it.length.coerceAtLeast(0) } ?: 0
            ServerBackupDownloadResult(
                true,
                "Server users and sales-bot data were downloaded.",
                size
            )
        } catch (error: Throwable) {
            ServerBackupDownloadResult(
                false,
                error.message ?: "Downloading the server backup failed."
            )
        } finally {
            runCatching { channel?.disconnect() }
            executor.executeDetailedAsRoot(
                connection,
                "rm -rf '$remoteDirectory' '$remoteArchive'",
                timeoutSeconds = 30
            )
        }
    }

    internal fun backupCommand(remoteDirectory: String, remoteArchive: String): String = """
        set -euo pipefail
        umask 077
        work='$remoteDirectory'
        archive='$remoteArchive'
        rm -rf "${'$'}work" "${'$'}archive"
        install -d -m 700 "${'$'}work"
        list="${'$'}work/files.list"
        : > "${'$'}list"
        for path in \
          /etc/x-ui \
          /etc/marzban \
          /opt/marzban \
          /var/lib/marzban \
          /etc/pasarguard \
          /opt/pasarguard \
          /var/lib/pasarguard \
          /etc/hiddify-manager \
          /opt/hiddify-manager \
          /var/lib/moonvpn \
          /etc/moongate-bot \
          /var/lib/moongate-bot \
          /opt/moongate-bot \
          /etc/wireguard \
          /etc/systemd/system/moonvpn-relay-forward.service \
          /etc/systemd/system/moonvpn-relay-main-client.service \
          /etc/systemd/system/moonvpn-relay-tcp-client.service; do
          if [ -e "${'$'}path" ]; then
            printf '%s\n' "${'$'}{path#/}" >> "${'$'}list"
          fi
        done
        {
          printf 'created_utc=%s\n' "${'$'}(date -u +%FT%TZ)"
          printf 'hostname=%s\n' "${'$'}(hostname)"
          printf 'included_paths=\n'
          sed 's/^/  \//g' "${'$'}list"
          systemctl is-active x-ui 2>/dev/null | sed 's/^/x-ui=/' || true
          systemctl is-active marzban 2>/dev/null | sed 's/^/marzban=/' || true
          systemctl is-active moongate-bot 2>/dev/null | sed 's/^/moongate-bot=/' || true
        } > "${'$'}work/MOONGATE_BACKUP_INFO.txt"
        test -s "${'$'}list" || {
          echo 'No supported panel, MoonGate, Relay or sales-bot data was found.' >&2
          exit 2
        }
        tar --ignore-failed-read -C / -czf "${'$'}archive" \
          -T "${'$'}list" -C "${'$'}work" MOONGATE_BACKUP_INFO.txt
        test -s "${'$'}archive"
        chmod 600 "${'$'}archive"
        printf 'MOON_BACKUP_READY=%s\n' "${'$'}archive"
    """.trimIndent()

    private fun ServerInfo.toConnectionInfo() = ServerConnectionInfo(
        host = ip,
        port = sshPort,
        username = sshUsername,
        password = sshPassword
    )
}
