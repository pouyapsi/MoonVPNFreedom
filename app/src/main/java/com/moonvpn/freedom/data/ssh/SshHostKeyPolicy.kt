package com.moonvpn.freedom.data.ssh

import android.content.Context
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import com.jcraft.jsch.UserInfo
import java.io.File

object SshHostKeyPolicy {
    private var knownHostsPath: String? = null

    @Synchronized
    fun initialize(context: Context) {
        val directory = File(context.applicationContext.noBackupFilesDir, "ssh").apply { mkdirs() }
        val file = File(directory, "known_hosts").apply {
            if (!exists()) createNewFile()
            setReadable(false, false)
            setWritable(false, false)
            setReadable(true, true)
            setWritable(true, true)
        }
        knownHostsPath = file.absolutePath
    }

    fun configure(jsch: JSch, session: Session, host: String, port: Int) {
        val path = checkNotNull(knownHostsPath) { "SSH host-key storage is not initialized." }
        jsch.setKnownHosts(path)
        val repositoryHost = if (port == 22) host.trim() else "[${host.trim()}]:$port"
        val firstUse = jsch.hostKeyRepository.getHostKey(repositoryHost, null).isEmpty()
        session.setConfig("StrictHostKeyChecking", "ask")
        session.setConfig("HashKnownHosts", "yes")
        session.userInfo = FirstUseOnlyUserInfo(firstUse)
    }

    @Synchronized
    fun forget(host: String, port: Int) {
        val path = knownHostsPath ?: return
        val repositoryHost = if (port == 22) host.trim() else "[${host.trim()}]:$port"
        runCatching {
            JSch().apply { setKnownHosts(path) }
                .hostKeyRepository.remove(repositoryHost, null)
        }
    }

    internal fun acceptsPrompt(firstUse: Boolean, message: String): Boolean =
        firstUse && message.startsWith("The authenticity of host '") &&
            message.contains("can't be established")

    private class FirstUseOnlyUserInfo(private val firstUse: Boolean) : UserInfo {
        override fun getPassphrase(): String? = null
        override fun getPassword(): String? = null
        override fun promptPassphrase(message: String?): Boolean = false
        override fun promptPassword(message: String?): Boolean = false
        override fun promptYesNo(message: String?): Boolean =
            message?.let { acceptsPrompt(firstUse, it) } == true
        override fun showMessage(message: String?) = Unit
    }
}
