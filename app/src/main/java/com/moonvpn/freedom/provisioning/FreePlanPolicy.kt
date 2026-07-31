package com.moonvpn.freedom.provisioning

import com.moonvpn.freedom.installer.PanelType
import java.time.Clock
import java.time.Duration
import java.time.Instant

/**
 * The free-plan limits are deliberately enforced outside the UI.
 * Any future API or screen must pass through [validate] before provisioning.
 */
object FreePlanPolicy {
    const val VALIDITY_DAYS = 7L
    const val MAX_IPS = 3
    const val MAX_INBOUNDS = 1
    const val MAX_HOSTS = 1
    val PANEL = PanelType.MARZBAN

    fun expiresAt(clock: Clock = Clock.systemUTC()): Instant =
        clock.instant().plus(Duration.ofDays(VALIDITY_DAYS))

    fun validate(request: FreeProvisioningRequest): FreeProvisioningRequest {
        require(request.panel == PANEL) { "Free plan supports Marzban only." }
        require(request.inboundTags.size == MAX_INBOUNDS) {
            "Free plan requires exactly one inbound."
        }
        require(request.hosts.size == MAX_HOSTS) {
            "Free plan requires exactly one host."
        }
        require(request.ipLimit == MAX_IPS) {
            "Free plan IP limit must be exactly $MAX_IPS."
        }

        val lifetime = Duration.between(request.issuedAt, request.expiresAt)
        require(!lifetime.isNegative && !lifetime.isZero) {
            "Free plan expiration must be in the future."
        }
        require(lifetime <= Duration.ofDays(VALIDITY_DAYS)) {
            "Free plan validity cannot exceed $VALIDITY_DAYS days."
        }
        return request
    }
}

