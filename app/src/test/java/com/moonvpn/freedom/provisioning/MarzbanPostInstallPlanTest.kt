package com.moonvpn.freedom.provisioning

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarzbanPostInstallPlanTest {
    private val credentials = PanelAdminCredentials(
        username = "moon_admin",
        password = "LongRandomPassword_123!"
    )

    @Test
    fun userValuesAreEncodedInsteadOfInterpolatedIntoCommands() {
        val plan = MarzbanPostInstallPlanFactory.create(
            rawDomain = "vpn.example.com",
            email = "owner@example.com",
            credentials = credentials
        )

        val commands = listOf(
            plan.dnsCheckCommand,
            plan.issueCertificateCommand,
            plan.importAdminCommand,
            plan.verifyCommand
        ).joinToString("\n")

        assertFalse(commands.contains(credentials.password))
        assertFalse(commands.contains("owner@example.com"))
        assertTrue(commands.contains("base64 -d"))
        assertTrue(plan.importAdminCommand.contains("trap cleanup"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsShellSyntaxAsDomain() {
        MarzbanPostInstallPlanFactory.create(
            rawDomain = "vpn.example.com;reboot",
            email = "owner@example.com",
            credentials = credentials
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsWeakAdminPassword() {
        MarzbanPostInstallPlanFactory.create(
            rawDomain = "vpn.example.com",
            email = "owner@example.com",
            credentials = credentials.copy(password = "short")
        )
    }
}
