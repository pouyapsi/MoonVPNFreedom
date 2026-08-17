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
        assertTrue(plan.issueCertificateCommand.contains("--webroot /var/www/moonvpn-acme"))
        assertTrue(plan.issueCertificateCommand.contains("--install-cert --ecc"))
        assertTrue(plan.issueCertificateCommand.contains("acme_fullchain"))
        assertTrue(plan.issueCertificateCommand.contains("missing_packages"))
        assertTrue(plan.issueCertificateCommand.contains("Acquire::Retries=3"))
        assertTrue(plan.verifyCommand.contains("/dashboard/"))
        assertTrue(plan.verifyCommand.contains("--resolve"))
        assertFalse(plan.verifyCommand.contains(":8000"))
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
