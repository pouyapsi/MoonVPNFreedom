package com.moonvpn.freedom.provisioning

/**
 * Produces a validated server-side contract. The actual Marzban API call must
 * only be made from a trusted backend/SSH session after capability discovery.
 */
class FreeProvisioningService(
    private val marzban: MarzbanFreeUserProvisioner = MarzbanFreeUserProvisioner()
) {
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

    suspend fun provision(
        server: com.moonvpn.freedom.data.server.ServerConnectionInfo,
        request: FreeProvisioningRequest,
        capabilities: ProvisioningCapabilities
    ): FreeProvisioningResult {
        val prepared = prepare(request, capabilities)
        if (prepared is FreeProvisioningResult.Blocked) return prepared
        return runCatching {
            FreeProvisioningResult.Provisioned(marzban.create(server, request))
        }.getOrElse { error ->
            FreeProvisioningResult.Blocked(
                error.message ?: "Marzban user creation failed."
            )
        }
    }
}
