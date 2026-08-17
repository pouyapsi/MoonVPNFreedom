package com.moonvpn.freedom.provisioning

import com.moonvpn.freedom.installer.PanelType

data class FreeProvisioningRequest(
    val username: String,
    val protocol: String,
    val inboundTags: Set<String>,
    val hosts: Set<String>,
    val issuedAtEpochSeconds: Long,
    val expiresAtEpochSeconds: Long,
    val panel: PanelType
) {
    companion object {
        fun create(
            username: String,
            protocol: String,
            inboundTag: String,
            host: String,
            nowEpochSeconds: () -> Long = { System.currentTimeMillis() / 1_000L }
        ): FreeProvisioningRequest {
            val now = nowEpochSeconds()
            return FreePlanPolicy.validate(
                FreeProvisioningRequest(
                    username = username,
                    protocol = protocol,
                    inboundTags = setOf(inboundTag),
                    hosts = setOf(host),
                    issuedAtEpochSeconds = now,
                    expiresAtEpochSeconds = FreePlanPolicy.expiresAt(now),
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
