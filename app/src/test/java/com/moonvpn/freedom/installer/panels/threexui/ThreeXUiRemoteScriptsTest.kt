package com.moonvpn.freedom.installer.panels.threexui

import java.io.File
import java.nio.file.Files
import java.util.Base64
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.installer.threeXUiMainAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThreeXUiRemoteScriptsTest {
    @Test fun parsesOwnedResumeInspection() {
        val parsed = ThreeXUiInspection.parse(
            "noise\nMOON_PREFLIGHT=ubuntu|1000000|5000000|1|1\n"
        )
        assertNotNull(parsed)
        assertEquals("ubuntu", parsed?.os)
        assertTrue(parsed?.existingXUi == true)
        assertTrue(parsed?.ownedByMoonVpn == true)
    }

    @Test fun officialInstallAndProvisioningAreResumable() {
        val script = ThreeXUiRemoteScripts.install("dXNlcg==", "cGFzc3dvcmQ=", "ZXhhbXBsZS5jb20=", "YUBiLmNvbQ==")
        assertTrue(script.contains("XUI_NONINTERACTIVE=1"))
        assertTrue(script.contains("XUI_SSL_MODE=domain"))
        assertTrue(script.contains(ThreeXUiRemoteScripts.OWNERSHIP_MARKER))
        assertTrue(script.contains("status=$?"))
        assertTrue(script.contains("Moon VLESS TLS"))
        assertTrue(script.contains("Moon Direct TLS"))
        assertTrue(script.contains("MOON_XUI_CERT"))
        assertTrue(script.contains("/panel/api/clients/del/"))
        assertTrue(script.contains("MOON_DELIVERY_EVIDENCE=host,subscription,endpoint,user_deleted"))
        assertFalse(script.contains("/etc/letsencrypt/live/"))
        assertFalse(script.contains("Refusing to overwrite existing 3x-ui inbounds"))
    }

    @Test fun parsesVerifiedDeliveryEvidence() {
        val evidence = ThreeXUiDeliveryEvidenceParser.parse(
            """
                MOON_INBOUND=VLESS_TLS:41815
                MOON_DELIVERY_EVIDENCE=host,subscription,endpoint,user_deleted
                MOON_PANEL_URL=https://panel.example.com:46929/moon/
            """.trimIndent()
        )

        assertNotNull(evidence)
        assertEquals("VLESS_TLS", evidence?.inbounds?.single()?.protocol?.name)
        assertEquals(41815, evidence?.inbounds?.single()?.port)
        assertTrue(evidence?.testUserDeleted == true)
    }

    @Test fun selectedInstallKeepsAllInboundsAndCreatesRelayAndMainModels() {
        val spec = Base64.getEncoder().encodeToString(
            "VLESS_REALITY|24001\nVLESS_XHTTP|24002\nHYSTERIA2|24003".toByteArray()
        )
        val script = ThreeXUiRemoteScripts.install(
            "dXNlcg==",
            "cGFzc3dvcmQ=",
            "cmVsYXkuZXhhbXBsZS5jb20=",
            "YUBiLmNvbQ==",
            spec,
            "bWFpbi5leGFtcGxlLmNvbQ==",
            relayEnabled = true
        )

        assertTrue(script.contains("MOON_XUI_ACTION=provision"))
        assertTrue(script.contains("MoonGate \" + route_name"))
        assertTrue(script.contains("legacy_remark = \"MoonVPN \" + route_name"))
        assertTrue(script.contains("value.endswith(suffix)"))
        assertTrue(script.contains("value = value[:-len(suffix)]"))
        assertTrue(script.contains("routes_per_inbound = 2 if state.get(\"relayEnabled\") else 1"))
        assertTrue(script.contains("MOON_XUI_RELAY_ENABLED=\"1\""))
        assertTrue(script.contains("MOON_ROUTE_MODELS="))
        assertTrue(script.contains("/panel/api/inbounds/update/"))
        assertTrue(script.contains("Moon Direct TLS\" if migrated_legacy"))
    }

    @Test fun selectedInstallWithoutRelayRequiresOnlyMainModels() {
        val spec = Base64.getEncoder().encodeToString("VLESS_REALITY|24001".toByteArray())
        val script = ThreeXUiRemoteScripts.install(
            "dXNlcg==",
            "cGFzc3dvcmQ=",
            "cGFuZWwuZXhhbXBsZS5jb20=",
            "YUBiLmNvbQ==",
            spec,
            "MTk4LjUxLjEwMC4y",
            relayEnabled = false
        )

        assertTrue(script.contains("MOON_XUI_RELAY_ENABLED=\"0\""))
        assertTrue(script.contains("if relay_enabled:"))
        assertTrue(script.contains("expected_addresses = [state[\"mainAddress\"]]"))
        assertTrue(script.contains("elif action == \"verify-or-provision\":\n    state = reconcile(specs)"))
    }

    @Test fun parsesEveryVerifiedInboundMarker() {
        val evidence = ThreeXUiDeliveryEvidenceParser.parse(
            """
                MOON_INBOUND=VLESS_REALITY:24001
                MOON_INBOUND=VLESS_XHTTP:24002
                MOON_INBOUND=HYSTERIA2:24003
                MOON_ROUTE_MODELS=6
                MOON_DELIVERY_EVIDENCE=host,subscription,endpoint,user_deleted
            """.trimIndent()
        )

        assertEquals(3, evidence?.inbounds?.size)
    }

    @Test fun directInstallUsesDomainForMainAddressWithoutRelay() {
        val server = ServerConnectionInfo(
            host = "141.95.8.234",
            username = "root",
            password = "secret",
            domain = "moonvps.digshop.org",
            hasRelay = false
        )

        assertEquals("moonvps.digshop.org", threeXUiMainAddress(server, "moonvps.digshop.org"))
    }

    @Test fun relayInstallKeepsDirectAddressSeparateFromRelayDomain() {
        val server = ServerConnectionInfo(
            host = "202.133.90.26",
            username = "root",
            password = "secret",
            domain = "relay.example.com",
            directDomain = "direct.example.com",
            hasRelay = true
        )

        assertEquals("direct.example.com", threeXUiMainAddress(server, "relay.example.com"))
    }

    @Test fun refusesDeliveryWithoutCompleteEvidenceMarker() {
        assertNull(ThreeXUiDeliveryEvidenceParser.parse("MOON_INBOUND=VLESS_TLS:41815"))
    }

    @Test fun generatedShellHasValidSyntaxWhenBashIsAvailable() {
        val bash = File("C:/Program Files/Git/bin/bash.exe").takeIf(File::isFile) ?: return
        val scripts = listOf(
            ThreeXUiRemoteScripts.createBackup,
            ThreeXUiRemoteScripts.inspect,
            ThreeXUiRemoteScripts.install("dXNlcg==", "cGFzc3dvcmQ=", "ZXhhbXBsZS5jb20=", "YUBiLmNvbQ=="),
            ThreeXUiRemoteScripts.install(
                "dXNlcg==",
                "cGFzc3dvcmQ=",
                "ZXhhbXBsZS5jb20=",
                "YUBiLmNvbQ==",
                Base64.getEncoder().encodeToString("VLESS_REALITY|24001\nHYSTERIA2|24002".toByteArray()),
                "MTk4LjUxLjEwMC4y",
                relayEnabled = true
            ),
            ThreeXUiRemoteScripts.verifySelected(
                "ZXhhbXBsZS5jb20=",
                "MTk4LjUxLjEwMC4y",
                Base64.getEncoder().encodeToString("VLESS_REALITY|24001\nHYSTERIA2|24002".toByteArray()),
                relayEnabled = true
            ),
            ThreeXUiRemoteScripts.verify,
            ThreeXUiRemoteScripts.cleanupNewInstall,
            ThreeXUiRemoteScripts.restore("/var/backups/moonvpn/3x-ui-20260825T000000Z.tar.gz")
        )
        scripts.forEach { script ->
            val file = Files.createTempFile("moon-3x-ui-", ".sh").toFile()
            try {
                file.writeText(script)
                val process = ProcessBuilder(bash.absolutePath, "-n", file.absolutePath)
                    .redirectErrorStream(true)
                    .start()
                val output = process.inputStream.bufferedReader().readText()
                assertEquals(output, 0, process.waitFor())
                assertFalse(output, output.contains("here-document"))
            } finally {
                file.delete()
            }
        }
    }

    @Test fun provisioningPythonHasValidSyntaxWhenPythonIsAvailable() {
        val python = sequenceOf("python.exe", "python3.exe")
            .map { name -> File("C:/Windows/$name") }
            .firstOrNull(File::isFile)
            ?: runCatching {
                ProcessBuilder("python", "--version").start().also { it.waitFor() }
            }.getOrNull()?.takeIf { it.exitValue() == 0 }?.let { File("python") }
            ?: return
        val file = Files.createTempFile("moon-3x-ui-provisioning-", ".py").toFile()
        try {
            file.writeText(ThreeXUiProvisioningPython.script)
            val process = ProcessBuilder(
                python.path,
                "-c",
                "import pathlib,sys; compile(pathlib.Path(sys.argv[1]).read_text(encoding='utf-8'), sys.argv[1], 'exec')",
                file.absolutePath
            ).redirectErrorStream(true).start()
            val output = process.inputStream.bufferedReader().readText()
            assertEquals(output, 0, process.waitFor())
        } finally {
            file.delete()
        }
    }
}
