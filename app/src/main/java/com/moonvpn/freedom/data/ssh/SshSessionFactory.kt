package com.moonvpn.freedom.data.ssh

import com.jcraft.jsch.JSch
import com.jcraft.jsch.JSchChangedHostKeyException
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
            val jsch = JSch()
            val session = jsch.getSession(username, host.trim(), port)
            try {
                session.setPassword(password)
                SshHostKeyPolicy.configure(jsch, session, host, port)
                session.setConfig("PreferredAuthentications", "password,keyboard-interactive")
                session.setConfig("PubkeyAuthentication", "no")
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
                // Socket routing is resolved at connection time.
                session.setSocketFactory(VpnBypassSocketFactory)
                session.connect(timeoutMillis)
                return session
            } catch (error: Throwable) {
                if (error is JSchChangedHostKeyException ||
                    error.message.orEmpty().contains("HostKey has been changed", ignoreCase = true)
                ) throw error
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
        CompatibilityProfile(
            serverHostKeys = "rsa-sha2-512,rsa-sha2-256",
            keyExchange = "diffie-hellman-group14-sha256,diffie-hellman-group16-sha512," +
                "diffie-hellman-group18-sha512,diffie-hellman-group-exchange-sha256",
            ciphers = "aes128-ctr,aes192-ctr,aes256-ctr",
            macs = "hmac-sha2-256,hmac-sha2-512"
        ),
        CompatibilityProfile(
            serverHostKeys = "ssh-ed25519,rsa-sha2-512,rsa-sha2-256",
            keyExchange = "diffie-hellman-group-exchange-sha256,diffie-hellman-group14-sha256," +
                "diffie-hellman-group16-sha512,diffie-hellman-group18-sha512",
            ciphers = "aes128-ctr,aes192-ctr,aes256-ctr",
            macs = "hmac-sha2-256,hmac-sha2-512"
        )
    )
}
