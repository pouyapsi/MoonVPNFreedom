package com.moonvpn.freedom.provisioning

import com.moonvpn.freedom.installer.PanelType
import java.time.Clock
import java.time.Instant

data class FreeProvisioningRequest(
    val username: String,
    val protocol: String,
    val inboundTags: Set<String>,
    val hosts: Set<String>,
    val issuedAt: Instant,
    val expiresAt: Instant,
    val panel: PanelType
) {
    companion object {
        fun create(
            username: String,
            protocol: String,
            inboundTag: String,
            host: String,
            clock: Clock = Clock.systemUTC()
        ): FreeProvisioningRequest {
            val now = clock.instant()
            return FreePlanPolicy.validate(
                FreeProvisioningRequest(
                    username = username,
                    protocol = protocol,
                    inboundTags = setOf(inboundTag),
                    hosts = setOf(host),
                    issuedAt = now,
                    expiresAt = FreePlanPolicy.expiresAt(clock),
                    panel = FreePlanPolicy.PANEL
                )
            )
        }
    }
}

enum class ProvisioningCapability {
    USER_EXPIRATION,
    SINGLE_INBOUND,
    SINGLE_HOST
}

data class ProvisioningCapabilities(
    val supported: Set<ProvisioningCapability>
) {
    fun requireFreePlanSupport() {
        val required = ProvisioningCapability.entries.toSet()
        val missing = required - supported
        require(missing.isEmpty()) {
            "Server cannot safely enforce the free plan. Missing: ${missing.joinToString()}."
        }
    }
}

sealed interface FreeProvisioningResult {
    data class Ready(
        val request: FreeProvisioningRequest,
        val expireUnixSeconds: Long
    ) : FreeProvisioningResult

    data class Provisioned(
        val user: MarzbanProvisionedUser
    ) : FreeProvisioningResult

    data class Blocked(val reason: String) : FreeProvisioningResult
}
