package com.moonvpn.freedom.feature.server

import com.moonvpn.freedom.data.model.ServerInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class ServerDomainTopologyTest {
    private val relayServer = ServerInfo(
        id = "main",
        ip = "91.228.186.211",
        domain = "panel.example.com",
        directDomain = "direct.example.com",
        hasRelay = true,
        relayIp = "188.121.107.168"
    )

    @Test fun separatesAndNormalizesDirectAndRelayDomains() {
        val result = ServerDomainTopologyPlanner.create(
            relayServer,
            listOf(" ONE.example.com. ", "one.example.com"),
            listOf("relay-one.example.net")
        ).getOrThrow()

        assertEquals(listOf("one.example.com"), result.direct.map { it.domain })
        assertEquals("91.228.186.211", result.direct.single().expectedAddress)
        assertEquals("188.121.107.168", result.relay.single().expectedAddress)
    }

    @Test fun rejectsSameDomainOnBothRoutes() {
        assertTrue(
            ServerDomainTopologyPlanner.create(
                relayServer,
                listOf("shared.example.com"),
                listOf("shared.example.com")
            ).isFailure
        )
    }

    @Test fun rejectsRelayDomainsUntilRelayIsConfigured() {
        assertTrue(
            ServerDomainTopologyPlanner.create(
                relayServer.copy(hasRelay = false, relayIp = ""),
                emptyList(),
                listOf("relay.example.com")
            ).isFailure
        )
    }

    @Test fun generatedScriptDoesNotCallThePanelInstaller() {
        val topology = ServerDomainTopologyPlanner.create(
            relayServer,
            listOf("one.example.com"),
            listOf("relay-one.example.net")
        ).getOrThrow()
        val script = ThreeXUiDomainRoutesScript.build(topology)

        assertTrue("/panel/api/hosts/add" in script)
        assertTrue("MOON_DOMAIN_ROUTES_VERIFIED=1" in script)
        assertTrue("urlsplit(\"//\" + value).hostname" in script)
        assertTrue("install.sh" !in script)
        assertTrue("apt-get" !in script)
    }

    @Test fun generatedShellAndEmbeddedPythonHaveValidSyntax() {
        val topology = ServerDomainTopologyPlanner.create(
            relayServer,
            listOf("one.example.com"),
            listOf("relay-one.example.net")
        ).getOrThrow()
        val script = ThreeXUiDomainRoutesScript.build(topology)
        val bash = File("C:/Program Files/Git/bin/bash.exe")
        assumeTrue(bash.isFile)
        val shellFile = File.createTempFile("domain-routes-", ".sh")
        val pythonFile = File.createTempFile("domain-routes-", ".py")
        try {
            shellFile.writeText(script)
            assertEquals(0, ProcessBuilder(bash.absolutePath, "-n", shellFile.absolutePath)
                .redirectErrorStream(true).start().waitFor())
            val python = script.substringAfter("<<'PY_ROUTES'\n").substringBefore("\nPY_ROUTES")
            assertTrue(python.isNotBlank())
            pythonFile.writeText(python)
            val py = ProcessBuilder("python", "-m", "py_compile", pythonFile.absolutePath)
                .redirectErrorStream(true).start()
            assertEquals(0, py.waitFor())
        } finally {
            shellFile.delete()
            pythonFile.delete()
            File(pythonFile.parentFile, "__pycache__").deleteRecursively()
        }
    }

    @Test fun verificationNormalizesThePortReturnedByThreeXUi() {
        val topology = ServerDomainTopologyPlanner.create(
            relayServer,
            listOf("this.example.com"),
            emptyList()
        ).getOrThrow()
        val script = ThreeXUiDomainRoutesScript.build(topology)
        val helper = "def host_values(row):" + script
            .substringAfter("def host_values(row):")
            .substringBefore("\ndef payload")
        val pythonFile = File.createTempFile("domain-host-values-", ".py")
        try {
            pythonFile.writeText(
                "import urllib.parse\n" + helper +
                    "\nprint(host_values({'hosts': ['this.example.com:38552']})[0])\n"
            )
            val process = ProcessBuilder("python", pythonFile.absolutePath)
                .redirectErrorStream(true)
                .start()
            val output = process.inputStream.bufferedReader().readText().trim()
            assertEquals(0, process.waitFor())
            assertEquals("this.example.com", output)
        } finally {
            pythonFile.delete()
        }
    }
}
