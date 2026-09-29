package com.moonvpn.freedom.feature.server

import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class ServerBackupDownloadServiceTest {
    @Test fun backupIncludesPanelUsersBotDataAndUsesTemporaryPaths() {
        val command = ServerBackupDownloadService().backupCommand(
            "/tmp/moongate-export-test",
            "/tmp/moongate-server-backup-test.tar.gz"
        )

        assertTrue("/etc/x-ui" in command)
        assertTrue("/var/lib/marzban" in command)
        assertTrue("/var/lib/moongate-bot" in command)
        assertTrue("/var/lib/moonvpn" in command)
        assertTrue("MOON_BACKUP_READY=" in command)
        assertTrue("rm -rf /" !in command)
    }

    @Test fun backupShellHasValidSyntax() {
        val bash = File("C:/Program Files/Git/bin/bash.exe")
        assumeTrue(bash.isFile)
        val file = File.createTempFile("server-backup-", ".sh")
        try {
            file.writeText(ServerBackupDownloadService().backupCommand(
                "/tmp/moongate-export-test",
                "/tmp/moongate-server-backup-test.tar.gz"
            ))
            val process = ProcessBuilder(bash.absolutePath, "-n", file.absolutePath)
                .redirectErrorStream(true).start()
            assertEquals(0, process.waitFor())
        } finally {
            file.delete()
        }
    }
}
