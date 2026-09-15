package com.moonvpn.freedom.feature.setup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerSetupValidatorTest {
    private fun valid(relay: Boolean = false) = ServerSetupInput(
        serverIp = "203.0.113.10",
        domain = "panel.example.com",
        sslEmail = "owner@example.com",
        sshUsername = "root",
        sshPassword = "ssh-secret",
        sshPort = "22",
        panelUsername = "moon_admin",
        panelPassword = "StrongPanelPassword!",
        relayEnabled = relay,
        relayIp = if (relay) "198.51.100.20" else "",
        relayUsername = if (relay) "root" else "",
        relayPassword = if (relay) "relay-secret" else "",
        relayPort = "22"
    )

    @Test
    fun completeMainServerAndPanelAccountAreAccepted() {
        assertTrue(ServerSetupValidator.errors(valid()).isEmpty())
    }

    @Test
    fun serverCanBeSavedBeforeDomainAndPanelAreChosen() {
        val serverOnly = valid().copy(
            domain = "",
            sslEmail = "",
            panelUsername = "",
            panelPassword = ""
        )
        assertTrue(ServerSetupValidator.serverOnlyErrors(serverOnly).isEmpty())
    }

    @Test
    fun enabledRelayRequiresAllRelayCredentials() {
        val errors = ServerSetupValidator.errors(
            valid(relay = true).copy(relayPassword = "")
        )
        assertTrue(errors.any { it.contains("Relay SSH password") })
    }

    @Test
    fun invalidDomainEmailPortAndWeakPanelPasswordAreRejected() {
        val errors = ServerSetupValidator.errors(
            valid().copy(
                domain = "not a domain",
                sslEmail = "bad",
                sshPort = "70000",
                panelPassword = "short"
            )
        )
        assertEquals(4, errors.size)
    }

    @Test
    fun optionalDirectDomainMustBeValidAndDifferent() {
        assertTrue(
            ServerSetupValidator.errors(
                valid().copy(directDomain = "direct.example.com")
            ).isEmpty()
        )
        assertTrue(
            ServerSetupValidator.errors(
                valid().copy(directDomain = "panel.example.com")
            ).any { it.contains("different") }
        )
        assertTrue(
            ServerSetupValidator.serverOnlyErrors(
                valid().copy(directDomain = "not a domain")
            ).any { it.contains("direct-connection") }
        )
    }
}
