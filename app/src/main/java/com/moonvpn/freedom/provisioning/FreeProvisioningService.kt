package com.moonvpn.freedom.provisioning

/**
 * Produces a validated server-side contract. The actual Marzban API call must
 * only be made from a trusted backend/SSH session after capability discovery.
 */
class FreeProvisioningService {
    fun prepare(
        request: FreeProvisioningRequest,
        capabilities: ProvisioningCapabilities
    ): FreeProvisioningResult =
        runCatching {
            capabilities.requireFreePlanSupport()
            val validated = FreePlanPolicy.validate(request)
            FreeProvisioningResult.Ready(
                request = validated,
                expireUnixSeconds = validated.expiresAt.epochSecond
            )
        }.getOrElse { error ->
            FreeProvisioningResult.Blocked(
                error.message ?: "Free-plan policy validation failed."
            )
        }
}

