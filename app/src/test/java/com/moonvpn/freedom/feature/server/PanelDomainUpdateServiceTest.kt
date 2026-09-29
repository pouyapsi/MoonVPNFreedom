package com.moonvpn.freedom.feature.server

import com.moonvpn.freedom.data.model.ServerInfo
import com.moonvpn.freedom.data.network.SshCommandResult
import com.moonvpn.freedom.installer.PanelType
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Test

class PanelDomainUpdateServiceTest {
    private val server = ServerInfo(
        id = "fixture",
        ip = "192.0.2.1",
        domain = "old.example.com",
        sshUsername = "root",
        sshPassword = "fixture",
        sslEmail = "owner@example.com",
        panelName = PanelType.THREE_X_UI.name,
        installedInbounds = listOf("VLESS_REALITY:24001")
    )

    @Test fun domainOnlyRequestUsesDedicatedUpdater() = runBlocking {
        var calls = 0
        val updater = PanelDomainUpdateService { _, script ->
            calls++
            assertTrue(script.contains("new.example.com"))
            SshCommandResult(true, 0, "MOON_DOMAIN_VERIFIED=new.example.com", "")
        }
        val result = ServerSettingsApplyService(domainUpdater = updater).apply(
            server, "new.example.com", server.installedInbounds.toSet()
        )
        assertTrue(result.message, result.success)
        assertEquals(1, calls)
        assertEquals(server.installedInbounds, result.installedInbounds)
    }

    @Test fun simultaneousDomainAndInboundChangeIsRejectedBeforeConnecting() = runBlocking {
        val updater = PanelDomainUpdateService { _, _ -> error("must not connect") }
        val result = ServerSettingsApplyService(domainUpdater = updater).apply(
            server, "new.example.com", setOf("VLESS_REALITY:25001")
        )
        assertFalse(result.success)
        assertTrue(result.message.contains("separate operation"))
    }

    @Test fun unsupportedPanelDoesNotRunItsInstaller() = runBlocking {
        val updater = PanelDomainUpdateService { _, _ -> error("must not connect") }
        val result = updater.apply(PanelType.MARZBAN, server, "new.example.com")
        assertFalse(result.success)
        assertTrue(result.message.contains("installer was not started"))
    }

    @Test fun relayDomainRequiresTheRelayWorkflow() = runBlocking {
        val updater = PanelDomainUpdateService { _, _ -> error("must not connect") }
        val result = updater.apply(
            PanelType.THREE_X_UI, server.copy(hasRelay = true), "new.example.com"
        )
        assertFalse(result.success)
        assertTrue(result.message.contains("Relay workflow"))
    }

    @Test fun generatedScriptIsDomainOnlyAndHasValidShellSyntax() {
        val script = ThreeXUiDomainUpdateScript.build(
            "old.example.com", "new.example.com", "192.0.2.1", "owner@example.com"
        )
        assertFalse(script.contains("install.sh"))
        assertFalse(script.contains("apt-get"))
        assertFalse(script.contains("PanelInstallerRegistry"))
        assertTrue(script.contains("MOON_DOMAIN_ROLLBACK="))
        assertTrue(script.contains("MOON_DOMAIN_VERIFIED="))
        val bash = listOf(File("C:/Program Files/Git/bin/bash.exe"), File("/bin/bash"))
            .firstOrNull(File::exists)
        org.junit.Assume.assumeNotNull(bash)
        val file = File.createTempFile("moongate-domain-", ".sh")
        try {
            file.writeText(script)
            val process = ProcessBuilder(bash!!.absolutePath, "-n", file.absolutePath.replace('\\', '/'))
                .redirectErrorStream(true).start()
            val output = process.inputStream.bufferedReader().readText()
            assertEquals(output, 0, process.waitFor())
        } finally {
            file.delete()
        }
    }
}
