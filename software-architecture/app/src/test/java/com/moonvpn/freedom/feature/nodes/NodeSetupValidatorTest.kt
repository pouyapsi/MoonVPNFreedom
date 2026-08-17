package com.moonvpn.freedom.feature.nodes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NodeSetupValidatorTest {
    @Test
    fun registrySupportsTestedDistributedPanels() {
        assertNotNull(PanelNodeManagerRegistry.forPanel("PasarGuard"))
        assertNotNull(PanelNodeManagerRegistry.forPanel("Marzban"))
        assertNotNull(PanelNodeManagerRegistry.forPanel("Marzneshin"))
        assertNull(PanelNodeManagerRegistry.forPanel("Alireza X-UI"))
    }
    private fun valid() = NodeSetupInput(
        name = "Germany Node 1",
        address = "203.0.113.20",
        sshUsername = "root",
        sshPassword = "node-secret",
        sshPort = "22",
        servicePort = "62050",
        apiPort = "62051",
        coreConfigId = "1"
    )

    @Test
    fun validPasarguardNodeIsAccepted() {
        assertTrue(NodeSetupValidator.errors(valid()).isEmpty())
    }

    @Test
    fun duplicatePortsAndInvalidCoreAreRejected() {
        val errors = NodeSetupValidator.errors(
            valid().copy(apiPort = "62050", coreConfigId = "0")
        )
        assertEquals(2, errors.size)
    }

    @Test
    fun unsafeNameAndAddressAreRejected() {
        val errors = NodeSetupValidator.errors(
            valid().copy(name = "../bad", address = "https://bad host")
        )
        assertTrue(errors.size >= 2)
    }
}
