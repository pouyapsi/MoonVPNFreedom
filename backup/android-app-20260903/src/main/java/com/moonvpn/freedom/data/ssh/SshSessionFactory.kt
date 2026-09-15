package com.moonvpn.freedom.data.ssh

import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session

object SshSessionFactory {
    fun connect(
        username: String,
        password: String,
        host: String,
        port: Int,
        timeoutMillis: Int,
        serverAliveIntervalMillis: Int = 5_000,
        serverAliveCountMax: Int = 6
    ): Session {
        var lastError: Throwable? = null

        COMPATIBILITY_PROFILES.forEach { profile ->
            val session = JSch().getSession(username, host.trim(), port)
            try {
                session.setPassword(password)
                session.setConfig("StrictHostKeyChecking", "no")
                session.setConfig("PreferredAuthentications", "password,keyboard-interactive")
                session.setConfig("PubkeyAuthentication", "no")
                session.setConfig("HashKnownHosts", "no")
                session.setConfig("CheckCiphers", "aes128-ctr,aes192-ctr,aes256-ctr")
                session.setConfig("server_host_key", profile.serverHostKeys)
                session.setConfig("kex", profile.keyExchange)
                session.setConfig("cipher.s2c", profile.ciphers)
                session.setConfig("cipher.c2s", profile.ciphers)
                session.setConfig("mac.s2c", profile.macs)
                session.setConfig("mac.c2s", profile.macs)
                session.timeout = timeoutMillis
                session.serverAliveInterval = serverAliveIntervalMillis
                session.serverAliveCountMax = serverAliveCountMax
                session.connect(timeoutMillis)
                return session
            } catch (error: Throwable) {
                lastError = error
                runCatching { session.disconnect() }
            }
        }

        throw lastError ?: IllegalStateException("SSH connection failed.")
    }

    private data class CompatibilityProfile(
        val serverHostKeys: String,
        val keyExchange: String,
        val ciphers: String,
        val macs: String
    )

    private val COMPATIBILITY_PROFILES = listOf(
        // Android emulators and some old Android security providers can fail on
        // EC/EdDSA host keys even when desktop clients such as MobaXterm work.
        // Prefer RSA first, then widen the accepted set only if needed.
        CompatibilityProfile(
            serverHostKeys = "rsa-sha2-512,rsa-sha2-256,ssh-rsa",
            keyExchange = "diffie-hellman-group14-sha256,diffie-hellman-group16-sha512," +
                "diffie-hellman-group18-sha512,diffie-hellman-group-exchange-sha256," +
                "diffie-hellman-group14-sha1",
            ciphers = "aes128-ctr,aes192-ctr,aes256-ctr,aes128-cbc,aes192-cbc,aes256-cbc",
            macs = "hmac-sha2-256,hmac-sha2-512,hmac-sha1"
        ),
        CompatibilityProfile(
            serverHostKeys = "rsa-sha2-512,rsa-sha2-256,ssh-rsa,ssh-ed25519",
            keyExchange = "diffie-hellman-group-exchange-sha256,diffie-hellman-group14-sha256," +
                "diffie-hellman-group16-sha512,diffie-hellman-group18-sha512," +
                "diffie-hellman-group14-sha1",
            ciphers = "aes128-ctr,aes192-ctr,aes256-ctr",
            macs = "hmac-sha2-256,hmac-sha2-512,hmac-sha1"
        )
    )
}
