package com.moonvpn.freedom.installer.panels.hiddify

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HiddifyRemoteScriptsTest {
    @Test fun parsesOwnedResumeInspection() {
        val parsed = HiddifyInspection.parse(
            "MOON_PREFLIGHT=ubuntu|22.04|1500000|12000000|0|1|1\n"
        )
        assertNotNull(parsed)
        assertEquals("22.04", parsed?.version)
        assertTrue(parsed?.existingHiddify == true)
        assertTrue(parsed?.ownedByMoonVpn == true)
    }

    @Test fun supportsCurrentOfficialLayoutAndNonInteractiveResume() {
        val script = HiddifyRemoteScripts.install(
            "aGlkZGlmeS5leGFtcGxlLmNvbQ==",
            "dmxlc3NfcmVhbGl0eSx2bGVzc194aHR0cCxoeXN0ZXJpYTI=",
            "U3Ryb25nSGlkZGlmeVBhc3N3b3JkIQ=="
        )
        assertTrue(script.contains("/opt/hiddify-manager"))
        assertTrue(script.contains("/opt/hiddify-config"))
        assertTrue(script.contains("Hiddify-Manager/refs/heads/main/common/download.sh"))
        assertTrue(script.contains("TERM=xterm-256color CREATE_EASYSETUP_LINK=true"))
        assertTrue(script.contains("Mozilla/5.0 (Linux; Android 14)"))
        assertTrue(script.contains("apply_configs.sh\" --no-gui --no-log"))
        assertTrue(script.contains("release --no-gui"))
        assertTrue(script.contains("status=$?"))
        assertTrue(script.contains("run_official_install"))
        assertTrue(script.contains("MOON_HIDDIFY_INSTALLER_READY_BUT_STILL_RUNNING=1"))
        assertTrue(script.contains("MOON_HIDDIFY_INSTALLER_HARD_TIMEOUT=1"))
        assertTrue(script.contains("force_kill_process_tree"))
        assertTrue(script.contains("panel_cli_ready"))
        assertTrue(script.contains("panel_hiddify.get_account_panel_link(owner, host)"))
        assertTrue(script.contains("MOON_HIDDIFY_CONFIG_CHANGED="))
        assertTrue(script.contains("requested_profiles"))
        assertTrue(script.contains("missing_profiles"))
        assertTrue(script.contains("remaining_days|UserView|Traceback|Internal Server Error|Quick[ _-]?Setup"))
        assertTrue(script.contains("stop_stale_installers"))
        assertTrue(script.contains("cd \"${'$'}panel_workdir\""))
        assertTrue(script.contains("MOON_HIDDIFY_ADMIN_SECRET="))
        assertTrue(script.contains("MOON_HIDDIFY_ADMIN_PASSWORD"))
        assertTrue(script.contains("owner.password = admin_password"))
        assertTrue(script.contains("MOON_HIDDIFY_PASSWORD_REQUIRED=1"))
        assertTrue(script.contains("MOON_HIDDIFY_ENABLED_PROXY_COUNT="))
        assertTrue(script.contains("MOON_PANEL_SECRET="))
        assertTrue(script.contains(HiddifyRemoteScripts.OWNERSHIP_MARKER))
        assertTrue(script.contains(HiddifyRemoteScripts.PANEL_URL_FILE))
        assertTrue(script.contains(HiddifyRemoteScripts.APPLIED_STATE_FILE))
        assertTrue(script.contains(HiddifyRemoteScripts.INSTALL_LOG))
        assertTrue(script.contains("MOON_HIDDIFY_STATE_SIGNATURE="))
        assertFalse(script.contains("check_hiddify_panel"))
        assertFalse(script.contains("https://i.hiddify.com/release"))
        assertFalse(script.contains("MOON_HIDDIFY_APPLY_EXITED_NONZERO_BUT_HEALTHY=1"))
        assertFalse(script.contains("/{admin_path}/admin/"))
        assertFalse(script.contains("curl -kLsS"))
        assertFalse(script.contains("run_apply_configs \"${'$'}base\" || true"))
    }

    @Test fun embeddedHiddifyFinalizerIsValidPython() {
        val python = runCatching {
            ProcessBuilder("python", "--version").redirectErrorStream(true).start().also {
                check(it.waitFor() == 0)
            }
        }.getOrNull() ?: return
        python.inputStream.close()

        val script = HiddifyRemoteScripts.install(
            "aGlkZGlmeS5leGFtcGxlLmNvbQ==",
            "dmxlc3NfcmVhbGl0eSx2bGVzc194aHR0cCxoeXN0ZXJpYTI=",
            "U3Ryb25nSGlkZGlmeVBhc3N3b3JkIQ=="
        )
        val embedded = script
            .substringAfter("<<'PY_HIDDIFY_ADMIN'\n")
            .substringBefore("\nPY_HIDDIFY_ADMIN")
        assertTrue(embedded.startsWith("import os"))

        val file = Files.createTempFile("moon-hiddify-finalizer-", ".py").toFile()
        try {
            file.writeText(embedded)
            val process = ProcessBuilder("python", "-m", "py_compile", file.absolutePath)
                .redirectErrorStream(true)
                .start()
            val output = process.inputStream.bufferedReader().readText()
            assertEquals(output, 0, process.waitFor())
        } finally {
            file.delete()
            File(file.parentFile, "__pycache__").takeIf(File::isDirectory)?.deleteRecursively()
        }
    }

    @Test fun generatedShellHasValidSyntaxWhenBashIsAvailable() {
        val bash = File("C:/Program Files/Git/bin/bash.exe").takeIf(File::isFile) ?: return
        val scripts = listOf(
            HiddifyRemoteScripts.createBackup,
            HiddifyRemoteScripts.inspect,
            HiddifyRemoteScripts.install(
                "aGlkZGlmeS5leGFtcGxlLmNvbQ==",
                adminPassword64 = "U3Ryb25nSGlkZGlmeVBhc3N3b3JkIQ=="
            ),
            HiddifyRemoteScripts.verify(
                "aGlkZGlmeS5leGFtcGxlLmNvbQ==",
                adminPassword64 = "U3Ryb25nSGlkZGlmeVBhc3N3b3JkIQ=="
            ),
            HiddifyRemoteScripts.restore("/var/backups/moonvpn/hiddify-20260825T000000Z.tar.gz")
        )
        scripts.forEach { script ->
            val file = Files.createTempFile("moon-hiddify-", ".sh").toFile()
            try {
                file.writeText(script)
                val process = ProcessBuilder(bash.absolutePath, "-n", file.absolutePath)
                    .redirectErrorStream(true)
                    .start()
                val output = process.inputStream.bufferedReader().readText()
                assertEquals(output, 0, process.waitFor())
            } finally {
                file.delete()
            }
        }
    }
}
