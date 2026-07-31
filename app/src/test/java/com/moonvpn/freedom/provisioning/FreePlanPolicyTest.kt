package com.moonvpn.freedom.provisioning

import com.moonvpn.freedom.installer.PanelType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset

class FreePlanPolicyTest {
    private val now = Instant.parse("2026-07-31T00:00:00Z")
    private val clock = Clock.fixed(now, ZoneOffset.UTC)

    @Test
    fun factoryLocksFreeRequestToSevenDaysAndThreeIps() {
        val request = FreeProvisioningRequest.create(
            username = "moon_user",
            protocol = "vless",
            inboundTag = "VLESS TCP REALITY",
            host = "vpn.example.com",
            clock = clock
        )

        assertEquals(3, request.ipLimit)
        assertEquals(1, request.inboundTags.size)
        assertEquals(1, request.hosts.size)
        assertEquals(PanelType.MARZBAN, request.panel)
        assertEquals(Duration.ofDays(7), Duration.between(now, request.expiresAt))
    }

    @Test(expected = IllegalArgumentException::class)
    fun policyRejectsValidityLongerThanSevenDays() {
        FreePlanPolicy.validate(validRequest(expiresAt = now.plus(Duration.ofDays(8))))
    }

    @Test(expected = IllegalArgumentException::class)
    fun policyRejectsMoreThanOneInbound() {
        FreePlanPolicy.validate(
            validRequest(inboundTags = setOf("one", "two"))
        )
    }

    @Test
    fun provisioningFailsClosedWhenIpLimiterIsMissing() {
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

        assertTrue(result is FreeProvisioningResult.Blocked)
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
            now.plus(Duration.ofDays(7)).epochSecond,
            (result as FreeProvisioningResult.Ready).expireUnixSeconds
        )
    }

    private fun validRequest(
        inboundTags: Set<String> = setOf("VLESS TCP REALITY"),
        expiresAt: Instant = now.plus(Duration.ofDays(7))
    ) = FreeProvisioningRequest(
        username = "moon_user",
        protocol = "vless",
        inboundTags = inboundTags,
        hosts = setOf("vpn.example.com"),
        issuedAt = now,
        expiresAt = expiresAt,
        ipLimit = 3,
        panel = PanelType.MARZBAN
    )
}
