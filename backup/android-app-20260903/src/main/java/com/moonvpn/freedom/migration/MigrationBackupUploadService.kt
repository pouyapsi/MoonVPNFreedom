package com.moonvpn.freedom.migration

import com.jcraft.jsch.ChannelSftp
import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.data.ssh.SshSessionPool
import java.io.InputStream
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MigrationBackupUploadService(
    private val executor: SshCommandExecutor = SshCommandExecutor()
) {
    suspend fun upload(
        server: ServerConnectionInfo,
        input: InputStream,
        kind: BackupKind
    ): String = withContext(Dispatchers.IO) {
        require(kind == BackupKind.SQLITE || kind == BackupKind.TAR_GZIP)
        val id = UUID.randomUUID().toString()
        val extension = if (kind == BackupKind.SQLITE) "sqlite3" else "tar.gz"
        val temporary = "/tmp/moongate-migration-$id.upload"
        val destination = "/var/backups/moonvpn/marzban-upload-$id.$extension"
        val session = SshSessionPool.getOrConnect(
            username = server.username,
            password = server.password,
            host = server.host,
            port = server.port,
            timeoutMillis = 20_000
        )
        val channel = session.openChannel("sftp") as ChannelSftp
        try {
            channel.connect(20_000)
            channel.put(input, temporary, ChannelSftp.OVERWRITE)
        } finally {
            runCatching { channel.disconnect() }
        }
        val moved = executor.executeDetailedAsRoot(
            server,
            """
                set -eu
                install -d -m 700 /var/backups/moonvpn
                test -s '$temporary'
                install -m 600 '$temporary' '$destination'
                rm -f '$temporary'
                test -s '$destination'
            """.trimIndent(),
            timeoutSeconds = 120
        )
        if (!moved.success) {
            executor.executeDetailedAsRoot(server, "rm -f '$temporary' '$destination'", 30)
            error(moved.error ?: moved.stderr.ifBlank { "Migration backup upload failed." })
        }
        destination
    }
}
