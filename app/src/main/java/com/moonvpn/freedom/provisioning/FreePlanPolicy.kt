package com.moonvpn.freedom.provisioning

import com.moonvpn.freedom.installer.PanelType

/**
 * The free-plan limits are deliberately enforced outside the UI.
 * Any future API or screen must pass through [validate] before provisioning.
 */
object FreePlanPolicy {
    const val VALIDITY_DAYS = 7L
    const val VALIDITY_SECONDS = VALIDITY_DAYS * 24L * 60L * 60L
    const val MAX_INBOUNDS = 1
    const val MAX_HOSTS = 1
    val PANEL = PanelType.MARZBAN

    fun expiresAt(issuedAtEpochSeconds: Long): Long =
        issuedAtEpochSeconds + VALIDITY_SECONDS

    fun validate(request: FreeProvisioningRequest): FreeProvisioningRequest {
        require(request.panel == PANEL) { "Free plan supports Marzban only." }
        require(request.inboundTags.size == MAX_INBOUNDS) {
            "Free plan requires exactly one inbound."
        }
        require(request.hosts.size == MAX_HOSTS) {
            "Free plan requires exactly one host."
        }
        val lifetimeSeconds = request.expiresAtEpochSeconds - request.issuedAtEpochSeconds
        require(lifetimeSeconds > 0L) {
            "Free plan expiration must be in the future."
        }
        require(lifetimeSeconds <= VALIDITY_SECONDS) {
            "Free plan validity cannot exceed $VALIDITY_DAYS days."
        }
        return request
    }
}
