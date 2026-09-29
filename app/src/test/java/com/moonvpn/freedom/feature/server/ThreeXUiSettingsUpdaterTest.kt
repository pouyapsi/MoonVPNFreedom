package com.moonvpn.freedom.feature.server

import com.moonvpn.freedom.data.network.SshCommandResult
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.provisioning.InboundChoice
import com.moonvpn.freedom.provisioning.TunnelProtocol
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ThreeXUiSettingsUpdaterTest {
    private val server = ServerConnectionInfo("192.0.2.1", username = "root", password = "fixture",
        domain = "vpn.example.com")
    private val choices = listOf(InboundChoice(TunnelProtocol.VLESS_REALITY, 24001),
        InboundChoice(TunnelProtocol.SHADOWSOCKS_2022, 24002))
    private val marker = "MOON_DELIVERY_EVIDENCE=host,subscription,endpoint,user_deleted"
    private val complete = "MOON_INBOUND=VLESS_REALITY:24001\nMOON_INBOUND=SHADOWSOCKS_2022:24002\n$marker"

    private fun result(output: String, success: Boolean = true, errors: String = "") =
        SshCommandResult(success, if (success) 0 else 1, output, errors)

    @Test fun acceptsOnlyTheVerifiedSelection() = runBlocking {
        val updater = ThreeXUiSettingsUpdater { _, _ -> result(complete) }
        val applied = updater.apply(server, choices)
        assertTrue(applied.message, applied.success)
        assertEquals(listOf("VLESS_REALITY:24001", "SHADOWSOCKS_2022:24002"), applied.installedInbounds)
    }

    @Test fun rejectsMissingPartialExtraAndStaleEvidence() = runBlocking {
        listOf("", marker, "MOON_INBOUND=VLESS_REALITY:24001\n$marker",
            complete.replace("24002", "25002"), "$complete\nMOON_INBOUND=TROJAN_TLS:25003"
        ).forEach { output ->
            val applied = ThreeXUiSettingsUpdater { _, _ -> result(output) }.apply(server, choices)
            assertFalse(output, applied.success)
            assertTrue(applied.installedInbounds.isEmpty())
        }
    }

    @Test fun failedCommandCannotPublishSuccessfulEvidence() = runBlocking {
        val applied = ThreeXUiSettingsUpdater { _, _ ->
            result(complete, false, "MOON_SETTINGS_ERROR=Verification failed.\nMOON_SETTINGS_ROLLBACK=Restored.")
        }.apply(server, choices)
        assertFalse(applied.success)
        assertEquals("Verification failed.\nRestored.", applied.message)
    }

    @Test fun invalidSelectionDoesNotConnect() = runBlocking {
        val applied = ThreeXUiSettingsUpdater { _, _ -> error("Must not connect") }
            .apply(server, listOf(choices.first(), choices.first()))
        assertFalse(applied.success)
    }

    @Test fun settingsScriptDoesNotRunTheInstallerEntryPoint() {
        val script = ThreeXUiSettingsScripts.apply("vpn.example.com", "vpn.example.com", "VLESS_REALITY|24001", false)
        assertFalse(script.contains("if action == \"provision\":"))
        assertFalse(script.contains("install.sh"))
        assertFalse(script.contains("apt-get"))
        assertTrue(script.contains("sys.exit(apply_settings())"))
        assertTrue(script.contains("flock -n 9"))
    }

    @Test fun generatedShellHasValidSyntax() {
        val bash = listOf(File("C:/Program Files/Git/bin/bash.exe"), File("/bin/bash")).firstOrNull { it.exists() }
        org.junit.Assume.assumeNotNull(bash)
        val file = File.createTempFile("moongate-settings-", ".sh")
        try {
            file.writeText(ThreeXUiSettingsScripts.apply("vpn.example.com", "192.0.2.1",
                "VLESS_REALITY|24001\nSHADOWSOCKS_2022|24002", true))
            val process = ProcessBuilder(bash!!.absolutePath, "-n", file.absolutePath.replace('\\', '/'))
                .redirectErrorStream(true).start()
            val output = process.inputStream.bufferedReader().readText()
            assertEquals(output, 0, process.waitFor())
            assertEquals("Shell must not warn about an unterminated heredoc", "", output.trim())
            assertTrue(file.readLines().contains("PY_SETTINGS"))
        } finally {
            file.delete()
        }
    }
}
