package com.moonvpn.freedom.provisioning

import com.moonvpn.freedom.installer.PanelType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FreePlanPolicyTest {
    private val now = 1_775_088_000L

    @Test
    fun factoryLocksFreeRequestToSevenDaysWithoutIpLimit() {
        val request = FreeProvisioningRequest.create(
            username = "moon_user",
            protocol = "vless",
            inboundTag = "VLESS TCP REALITY",
            host = "vpn.example.com",
            nowEpochSeconds = { now }
        )

        assertEquals(1, request.inboundTags.size)
        assertEquals(1, request.hosts.size)
        assertEquals(PanelType.MARZBAN, request.panel)
        assertEquals(FreePlanPolicy.VALIDITY_SECONDS,
            request.expiresAtEpochSeconds - request.issuedAtEpochSeconds)
    }

    @Test(expected = IllegalArgumentException::class)
    fun policyRejectsValidityLongerThanSevenDays() {
        FreePlanPolicy.validate(
            validRequest(expiresAtEpochSeconds = now + 8L * 24L * 60L * 60L)
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun policyRejectsMoreThanOneInbound() {
        FreePlanPolicy.validate(
            validRequest(inboundTags = setOf("one", "two"))
        )
    }

    @Test
    fun provisioningDoesNotRequireAnIpLimiter() {
        val result = FreeProvisioningService().prepare(
            request = validRequest(),
            capabilities = ProvisioningCapabilities(
                supported = setOf(
                    ProvisioningCapability.USER_EXPIRATION,
                    ProvisioningCapability.SINGLE_INBOUND,
                    ProvisioningCapability.SINGLE_HOST
                )
            )
        )

        assertTrue(result is FreeProvisioningResult.Ready)
    }

    @Test
    fun provisioningUsesUtcUnixExpirationWhenAllCapabilitiesExist() {
        val result = FreeProvisioningService().prepare(
            request = validRequest(),
            capabilities = ProvisioningCapabilities(
                ProvisioningCapability.entries.toSet()
            )
        )

        assertTrue(result is FreeProvisioningResult.Ready)
        assertEquals(
            now + FreePlanPolicy.VALIDITY_SECONDS,
            (result as FreeProvisioningResult.Ready).expireUnixSeconds
        )
    }

    private fun validRequest(
        inboundTags: Set<String> = setOf("VLESS TCP REALITY"),
        expiresAtEpochSeconds: Long = now + FreePlanPolicy.VALIDITY_SECONDS
    ) = FreeProvisioningRequest(
        username = "moon_user",
        protocol = "vless",
        inboundTags = inboundTags,
        hosts = setOf("vpn.example.com"),
        issuedAtEpochSeconds = now,
        expiresAtEpochSeconds = expiresAtEpochSeconds,
        panel = PanelType.MARZBAN
    )
}
