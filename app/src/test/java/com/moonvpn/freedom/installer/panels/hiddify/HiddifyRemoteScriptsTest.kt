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
        assertTrue(script.contains("Hiddify-Manager/refs/heads/main/scripts/common/download.sh"))
        assertTrue(script.contains("TERM=xterm-256color CREATE_EASYSETUP_LINK=true"))
        assertTrue(script.contains("Mozilla/5.0 (Linux; Android 14)"))
        assertTrue(script.contains("find_apply_script"))
        assertTrue(script.contains("bash \"${'$'}apply_script\" --no-gui --no-log"))
        assertTrue(script.contains("find_panel_workdir"))
        assertTrue(script.contains("services/panel"))
        assertTrue(script.contains("scripts/apply_configs.sh"))
        assertTrue(script.contains("download_release_bootstrap"))
        assertTrue(script.contains("release --no-gui"))
        assertTrue(script.contains("status=$?"))
        assertTrue(script.contains("run_official_install"))
        assertTrue(script.contains("MOON_HIDDIFY_INSTALLER_READY_BUT_STILL_RUNNING=1"))
        assertTrue(script.contains("MOON_HIDDIFY_INSTALLER_HARD_TIMEOUT=1"))
        assertTrue(script.contains("def domain_is_sub_link_only(domain):"))
        assertTrue(script.contains("hiddify_runtime_dependencies_ready"))
        assertTrue(script.contains("find_hiddify_acme_client"))
        assertTrue(script.contains("services/acme.sh/lib/acme.sh"))
        assertTrue(script.contains("repair_interrupted_package_state"))
        assertTrue(script.contains("MOON_HIDDIFY_REPAIRING_PACKAGE_STATE=1"))
        assertTrue(script.contains("MOON_HIDDIFY_PACKAGE_STATE_READY=1"))
        assertTrue(script.contains("apt-get install -y --reinstall --"))
        assertTrue(script.contains("apt-get -f install -y"))
        assertTrue(script.contains("repair_hiddify_runtime_dependencies"))
        assertTrue(script.contains("MOON_HIDDIFY_REPAIRING_HAPROXY=1"))
        assertTrue(script.contains("MOON_HIDDIFY_REPAIRING_ACME=1"))
        assertTrue(script.contains("MOON_HIDDIFY_RUNTIME_DEPENDENCIES_READY=1"))
        assertTrue(script.contains("runtime_repaired=1"))
        assertTrue(script.contains("[ \"${'$'}runtime_repaired\" -eq 1 ]"))
        assertTrue(script.contains("Hiddify TLS frontend is incomplete after configuration."))
        assertTrue(script.contains("grep -Eq '####100####.*Done|Finished!'"))
        assertTrue(script.contains("mktemp /tmp/moon-hiddify-apply."))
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
        assertTrue(script.contains("from hiddifypanel.models import CustomProxy"))
        assertTrue(script.contains("def custom_proxy_profile(proxy):"))
        assertTrue(script.contains("MOON_HIDDIFY_PROXY_MODEL="))
        assertTrue(script.contains("MOON_HIDDIFY_MANAGER_VERSION="))
        assertTrue(script.contains("Domain.add_or_update(commit=False, **direct_domain_values(host))"))
        assertTrue(script.contains("MOON_PANEL_SECRET="))
        assertTrue(script.contains(HiddifyRemoteScripts.OWNERSHIP_MARKER))
        assertTrue(script.contains(HiddifyRemoteScripts.PANEL_URL_FILE))
        assertTrue(script.contains(HiddifyRemoteScripts.APPLIED_STATE_FILE))
        assertTrue(script.contains(HiddifyRemoteScripts.INSTALL_LOG))
        assertTrue(script.contains("MOON_HIDDIFY_STATE_SIGNATURE="))
        assertFalse(script.contains("check_hiddify_panel"))
        assertFalse(script.contains("Hiddify 12.3.3 did not provide proxy rows"))
        assertFalse(script.contains("beta --no-gui"))
        assertFalse(script.contains("https://i.hiddify.com/release"))
        assertFalse(script.contains("MOON_HIDDIFY_APPLY_EXITED_NONZERO_BUT_HEALTHY=1"))
        assertFalse(script.contains("/{admin_path}/admin/"))
        assertFalse(script.contains("curl -kLsS"))
        assertFalse(script.contains("run_apply_configs \"${'$'}base\" || true"))
        assertFalse(script.contains("bool(existing.sub_link_only)"))
        assertFalse(script.contains("if [ \"${'$'}n\" -ge 30 ] && [ \"${'$'}healthy_seen\" -ge 6 ]"))
    }

    @Test fun supportsLegacyAndHiddify13DomainModels() {
        val script = HiddifyRemoteScripts.install(
            "aGlkZGlmeS5leGFtcGxlLmNvbQ==",
            "dmxlc3NfcmVhbGl0eSx2bGVzc194aHR0cCxoeXN0ZXJpYTI=",
            "U3Ryb25nSGlkZGlmeVBhc3N3b3JkIQ=="
        )
        val embedded = script
            .substringAfter("<<'PY_HIDDIFY_ADMIN'\n")
            .substringBefore("\nPY_HIDDIFY_ADMIN")
        val compatibilityFunctions = "def domain_is_sub_link_only" + embedded
            .substringAfter("def domain_is_sub_link_only")
            .substringBefore("def set_bool")
        val runner = """
            class Direct:
                pass

            class DomainType:
                direct = Direct()

            class LegacyDomain:
                sub_link_only = True

            Domain = LegacyDomain
        """.trimIndent() + "\n" + compatibilityFunctions.trimIndent() + "\n" + """
            legacy = LegacyDomain()
            assert domain_is_sub_link_only(legacy) is True
            legacy_values = direct_domain_values('legacy.example.com')
            assert legacy_values['sub_link_only'] is False

            class CurrentDomain:
                def is_sub_link_only(self):
                    return False

            Domain = CurrentDomain
            current = CurrentDomain()
            assert domain_is_sub_link_only(current) is False
            current_values = direct_domain_values('current.example.com')
            assert 'sub_link_only' not in current_values
            assert current_values['mode'] is DomainType.direct
        """.trimIndent()

        val file = Files.createTempFile("moon-hiddify-domain-models-", ".py").toFile()
        try {
            file.writeText(runner)
            val process = ProcessBuilder("python", file.absolutePath)
                .redirectErrorStream(true)
                .start()
            val output = process.inputStream.bufferedReader().readText()
            assertEquals(output, 0, process.waitFor())
        } finally {
            file.delete()
        }
    }

    @Test fun mapsHiddify13CustomProxyRowsWithoutChangingLegacyFallback() {
        val script = HiddifyRemoteScripts.install(
            "aGlkZGlmeS5leGFtcGxlLmNvbQ==",
            "dmxlc3NfcmVhbGl0eSx2bGVzc194aHR0cCxoeXN0ZXJpYTI=",
            "U3Ryb25nSGlkZGlmeVBhc3N3b3JkIQ=="
        )
        val embedded = script
            .substringAfter("<<'PY_HIDDIFY_ADMIN'\n")
            .substringBefore("\nPY_HIDDIFY_ADMIN")
        val enumFunction = "def enum_value" + embedded
            .substringAfter("def enum_value")
            .substringBefore("def proxy_profile")
        val customFunction = "def custom_proxy_profile" + embedded
            .substringAfter("def custom_proxy_profile")
            .substringBefore("\napp =")
        val runner = enumFunction.trimIndent() + "\n" +
            customFunction.trimIndent() + "\n" + """
            class EnumValue:
                def __init__(self, value):
                    self.value = value

            class Row:
                def __init__(self, proto, transport, tls_layer, categories, slug):
                    self.proto = EnumValue(proto)
                    self.transport = EnumValue(transport)
                    self.tls_layer = EnumValue(tls_layer)
                    self.categories = categories
                    self.slug = slug

            cases = [
                (Row('vless', 'tcp', 'tls', ['vless', 'reality'], 'xray-reality-termination'), 'vless_reality'),
                (Row('vless', 'xhttp', 'tls_h2', ['vless', 'xhttp', 'tls'], 'xray-xhttp-vless-tls-h2'), 'vless_xhttp'),
                (Row('vless', 'grpc', 'tls', ['vless', 'grpc', 'tls'], 'xray-grpc-vless'), 'vless_grpc'),
                (Row('vless', 'http', 'tls_h1', ['vless', 'http', 'tls'], 'xray-rawhttp-vless'), 'vless_tls'),
                (Row('vmess', 'ws', 'tls', ['vmess', 'ws', 'tls'], 'xray-ws-vmess'), 'vmess_ws'),
                (Row('trojan', 'http', 'tls_h1', ['trojan', 'http', 'tls'], 'xray-rawhttp-trojan'), 'trojan_tls'),
                (Row('shadowsocks', 'other', 'http', ['shadowsocks'], 'hiddify-core-shadowsocks-shadowsocks2022'), 'shadowsocks_2022'),
                (Row('hysteria2', 'other', 'quic_tls', ['hysteria2'], 'hiddify-core-custom-hysteria2-quic'), 'hysteria2'),
                (Row('tuic', 'other', 'quic_tls', ['tuic'], 'hiddify-core-custom-tuic-quic'), 'tuic_v5'),
            ]
            for row, expected in cases:
                actual = custom_proxy_profile(row)
                assert actual == expected, (row.slug, actual, expected)
            """.trimIndent()

        val file = Files.createTempFile("moon-hiddify-v13-profiles-", ".py").toFile()
        try {
            file.writeText(runner)
            val process = ProcessBuilder("python", file.absolutePath)
                .redirectErrorStream(true)
                .start()
            val output = process.inputStream.bufferedReader().readText()
            assertEquals(output, 0, process.waitFor())
        } finally {
            file.delete()
        }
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
