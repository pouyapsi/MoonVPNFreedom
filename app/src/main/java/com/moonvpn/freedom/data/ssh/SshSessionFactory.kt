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
        serverAliveCountMax: Int = 6,
        purpose: SshConnectionPurpose = SshConnectionPurpose.SERVER_MANAGEMENT
    ): Session {
        var lastError: Throwable? = null

        SshCompatibilityProfiles.forPurpose(purpose).forEach { profile ->
            val jsch = JSch()
            val session = jsch.getSession(username, host.trim(), port)
            try {
                session.setPassword(password)
                SshHostKeyPolicy.configure(jsch, session, host, port)
                session.setConfig("PreferredAuthentications", "password,keyboard-interactive")
                session.setConfig("PubkeyAuthentication", "no")
                profile.serverHostKeys?.let { session.setConfig("server_host_key", it) }
                profile.keyExchange?.let { session.setConfig("kex", it) }
                profile.ciphers?.let {
                    session.setConfig("CheckCiphers", it)
                    session.setConfig("cipher.s2c", it)
                    session.setConfig("cipher.c2s", it)
                }
                profile.macs?.let {
                    session.setConfig("mac.s2c", it)
                    session.setConfig("mac.c2s", it)
                }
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
}
