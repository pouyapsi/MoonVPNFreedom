package com.moonvpn.freedom.security

/**
 * The Android client is not authoritative for payment, plan access, expiry,
 * device integrity, or one-time transaction use. The backend must verify these
 * values before issuing a short-lived entitlement for a protected operation.
 */
object SecurityPolicy {
    const val REQUIRE_SERVER_VERIFIED_ENTITLEMENT = true
    const val REQUIRE_PLAY_INTEGRITY_FOR_PROTECTED_CALLS = true
    const val ALLOW_LOCAL_PLUS_ACTIVATION = false
    const val ALLOW_CLEARTEXT_NETWORK_TRAFFIC = false

    val protectedOperations = setOf(
        "activate_plus",
        "configure_relay",
        "migrate_panel",
        "install_advanced_inbound",
        "reveal_panel_credentials",
        "submit_vps_order"
    )
}
