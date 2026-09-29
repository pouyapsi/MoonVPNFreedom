package com.moonvpn.freedom.data.ssh

internal data class SshCompatibilityProfile(
    val serverHostKeys: String? = null,
    val keyExchange: String? = null,
    val ciphers: String? = null,
    val macs: String? = null
)

internal object SshCompatibilityProfiles {
    private val libraryDefaults = SshCompatibilityProfile()

    private val conservativeRsa = SshCompatibilityProfile(
        serverHostKeys = "rsa-sha2-512,rsa-sha2-256,ssh-ed25519",
        keyExchange = "diffie-hellman-group14-sha256,diffie-hellman-group16-sha512," +
            "diffie-hellman-group18-sha512,diffie-hellman-group-exchange-sha256",
        ciphers = "aes128-ctr,aes192-ctr,aes256-ctr",
        macs = "hmac-sha2-256,hmac-sha2-512"
    )

    fun forPurpose(purpose: SshConnectionPurpose): List<SshCompatibilityProfile> =
        when (purpose) {
            // Current OpenSSH servers should negotiate their modern curve/host-key defaults first.
            SshConnectionPurpose.SERVER_MANAGEMENT -> listOf(libraryDefaults, conservativeRsa)

            // The VPN path historically behaves better with the conservative profile. Modern
            // defaults remain a fallback for servers which no longer advertise finite-field KEX.
            SshConnectionPurpose.VPN_OPTIMIZATION -> listOf(conservativeRsa, libraryDefaults)
        }
}
