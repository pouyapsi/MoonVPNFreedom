package com.moonvpn.freedom.data.ssh

/** Keeps server provisioning isolated from VPN-path optimization sessions. */
enum class SshConnectionPurpose {
    SERVER_MANAGEMENT,
    VPN_OPTIMIZATION
}
