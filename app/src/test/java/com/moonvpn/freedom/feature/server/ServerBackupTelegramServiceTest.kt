package com.moonvpn.freedom.feature.server

import com.moonvpn.freedom.data.model.ServerInfo
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class ServerBackupTelegramServiceTest {
    @Test fun destinationUsesInitialBotTokenAndNumericAdministratorId() {
        val configured = ServerBackupTelegramService().configuredBackupBot(
            ServerInfo(
                marzbanTelegramBotToken = "123456789:ABCDEFGHIJKLMNOPQRSTUVWXYZ",
                marzbanTelegramChatId = "999999",
                ownerTelegramId = "123456"
            )
        )

        assertEquals("123456789:ABCDEFGHIJKLMNOPQRSTUVWXYZ", configured.first)
        assertEquals("123456", configured.second)
    }

    @Test fun uploadUsesConfiguredBackupBotAndSplitsLargeArchives() {
        val command = ServerBackupTelegramService().telegramUploadCommand(
            "/tmp/moongate-server-backup-test.tar.gz"
        )

        assertTrue("api.telegram.org/bot" in command)
        assertTrue("sendDocument" in command)
        assertTrue("split -b" in command)
        assertTrue("MOON_BACKUP_TELEGRAM_SENT=1" in command)
        assertTrue("IFS= read -r bot_token" in command)
        assertFalse("123456:example-secret" in command)
        assertFalse("moongate-bot/bot.env" in command)
    }

    @Test fun telegramUploadShellHasValidSyntax() {
        val bash = File("C:/Program Files/Git/bin/bash.exe")
        assumeTrue(bash.isFile)
        val file = File.createTempFile("telegram-backup-", ".sh")
        try {
            file.writeText(ServerBackupTelegramService().telegramUploadCommand(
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
