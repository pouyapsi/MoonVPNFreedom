package com.moonvpn.freedom.data.ssh

import com.jcraft.jsch.Session
import java.security.MessageDigest

object SshSessionPool {
    private val sessions = mutableMapOf<String, Session>()

    @Synchronized
    fun getOrConnect(
        username: String,
        password: String,
        host: String,
        port: Int,
        timeoutMillis: Int,
        purpose: SshConnectionPurpose = SshConnectionPurpose.SERVER_MANAGEMENT
    ): Session {
        val normalizedHost = host.trim()
        val key = key(username, password, normalizedHost, port, purpose)
        sessions[key]?.takeIf { it.isConnected && it.isHealthy() }?.let { return it }
        sessions.remove(key)?.let { runCatching { it.disconnect() } }

        return SshSessionFactory.connect(
            username = username,
            password = password,
            host = normalizedHost,
            port = port,
            timeoutMillis = timeoutMillis,
            serverAliveIntervalMillis = 5_000,
            serverAliveCountMax = 12,
            purpose = purpose
        ).also { session ->
            sessions[key] = session
        }
    }

    @Synchronized
    fun invalidate(session: Session?) {
        if (session == null) return
        sessions.entries.removeAll { it.value == session }
        runCatching { session.disconnect() }
    }

    @Synchronized
    fun disconnectAll() {
        sessions.values.forEach { runCatching { it.disconnect() } }
        sessions.clear()
    }

    private fun key(
        username: String,
        password: String,
        host: String,
        port: Int,
        purpose: SshConnectionPurpose
    ): String = "${purpose.name}:${username}@${host}:${port}#${passwordFingerprint(password)}"

    private fun passwordFingerprint(password: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(password.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private fun Session.isHealthy(): Boolean =
        runCatching {
            sendKeepAliveMsg()
            true
        }.getOrDefault(false)
}
