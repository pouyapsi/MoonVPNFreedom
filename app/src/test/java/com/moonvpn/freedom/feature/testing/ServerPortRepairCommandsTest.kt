package com.moonvpn.freedom.feature.testing

import java.io.File
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class ServerPortRepairCommandsTest {
    @Test fun multiplePortsRunAndFirewallFailureCannotReportSuccess() {
        val bash = File("C:/Program Files/Git/bin/bash.exe")
        assumeTrue(bash.isFile)
        val folder = Files.createTempDirectory("moon-port-test-").toFile()
        try {
            val script = File(folder, "repair.sh").apply {
                writeText(ServerPortRepairCommands.create(listOf(22 to "tcp", 47231 to "tcp", 25490 to "udp")))
            }
            for (failure in listOf(false, true)) {
                val harness = "iptables() { return ${if (failure) 1 else 0}; }; export -f iptables; source \"${'$'}1\""
                val process = ProcessBuilder(bash.path, "--noprofile", "--norc", "-c", harness, "test", script.path).apply {
                    redirectErrorStream(true)
                }.start()
                val output = process.inputStream.bufferedReader().readText()
                val status = process.waitFor()
                if (failure) {
                    assertNotEquals(output, 0, status)
                    assertFalse(output.contains("MOON_PORT_REPAIR_COMPLETE"))
                } else {
                    assertEquals(output, 0, status)
                    assertTrue(output.contains("MOON_PORT_OPENED=47231/tcp"))
                    assertTrue(output.contains("MOON_PORT_OPENED=25490/udp"))
                    assertTrue(output.contains("MOON_PORT_REPAIR_COMPLETE"))
                }
                assertFalse(output, output.contains("here-document"))
            }
        } finally { folder.listFiles()?.forEach(File::delete); folder.delete() }
    }
}
