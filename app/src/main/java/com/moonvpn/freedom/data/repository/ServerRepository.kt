package com.moonvpn.freedom.data.repository

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.moonvpn.freedom.data.model.ServerInfo
import com.moonvpn.freedom.data.ssh.SshHostKeyPolicy
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONObject
import org.json.JSONArray
import java.net.URI

/**
 * In-memory compatibility store used by the current Compose wizard.
 * SSH passwords must not be written to ordinary preferences or backups.
 */
object ServerRepository {
    private var server: ServerInfo? = null
    private var savedServers: List<ServerInfo> = emptyList()
    private var context: Context? = null
    private var blankNextSetup = false

    fun initialize(value: Context) {
        context = value.applicationContext
        server = loadPersisted()
        savedServers = loadServerList()
    }

    fun saveServer(value: ServerInfo) {
        server = value
        persist(value)
    }

    /** Starts an independent add-server flow without touching the saved list. */
    fun beginNewServer() {
        server = null
        blankNextSetup = true
        preferences()?.edit()?.remove(IV)?.remove(PAYLOAD)?.apply()
    }

    fun getServer(): ServerInfo? = server

    fun consumeSetupInitial(): ServerInfo? {
        if (blankNextSetup) {
            blankNextSetup = false
            return null
        }
        return server
    }

    fun listServers(): List<ServerInfo> = savedServers

    fun selectServer(id: String): ServerInfo? = savedServers.firstOrNull { it.id == id }
        ?.also {
            blankNextSetup = false
            server = it
            persist(it)
        }

    fun saveCurrentToList(
        panelName: String,
        panelUrl: String,
        installedInbounds: List<String>,
        displayName: String = ""
    ): ServerInfo {
        val current = checkNotNull(server) { "No server is available to save." }
        val candidate = current.copy(
            name = displayName.trim().ifBlank { current.name.ifBlank { current.domain.ifBlank { current.ip } } },
            panelName = panelName,
            panelUrl = panelUrl,
            installedInbounds = installedInbounds.distinct()
        )
        val update = upsertSavedServer(savedServers, candidate)
        val saved = update.saved
        savedServers = update.servers
        server = saved
        persist(saved)
        persistServerList()
        return saved
    }

    fun removeServer(id: String) {
        val removed = savedServers.firstOrNull { it.id == id }
        savedServers = savedServers.filterNot { it.id == id }
        if (removed != null && savedServers.none {
                it.ip.equals(removed.ip, ignoreCase = true) && it.sshPort == removed.sshPort
            }
        ) {
            SshHostKeyPolicy.forget(removed.ip, removed.sshPort)
        }
        persistServerList()
        if (server?.id == id) {
            server = null
            preferences()?.edit()?.remove(IV)?.remove(PAYLOAD)?.apply()
        }
    }

    fun updateSavedServer(
        id: String,
        displayName: String,
        domain: String,
        installedInbounds: List<String>
    ): ServerInfo {
        val existing = checkNotNull(savedServers.firstOrNull { it.id == id }) {
            "Saved server was not found."
        }
        val normalizedDomain = domain.trim().lowercase()
        val oldHost = existing.domain.trim().lowercase()
        val updatedPanelUrl = when {
            existing.panelUrl.isBlank() || normalizedDomain.isBlank() -> existing.panelUrl
            oldHost.isNotBlank() -> existing.panelUrl.replaceFirst(oldHost, normalizedDomain, ignoreCase = true)
            else -> runCatching {
                val old = URI(existing.panelUrl)
                URI(
                    old.scheme ?: "https",
                    old.userInfo,
                    normalizedDomain,
                    old.port,
                    old.path,
                    old.query,
                    old.fragment
                ).toString()
            }.getOrDefault(existing.panelUrl)
        }
        val updated = existing.copy(
            name = displayName.trim().ifBlank { existing.name },
            domain = normalizedDomain,
            panelUrl = updatedPanelUrl,
            installedInbounds = installedInbounds.filter(String::isNotBlank).distinct()
        )
        savedServers = savedServers.map { if (it.id == id) updated else it }
        if (server?.id == id) {
            server = updated
            persist(updated)
        }
        persistServerList()
        return updated
    }

    fun updateRelay(
        relayIp: String,
        relayUsername: String,
        relayPassword: String,
        relayPort: Int,
        ready: Boolean = false
    ): ServerInfo {
        val current = checkNotNull(server) {
            "Main server must be saved before relay configuration."
        }
        check(!current.isRelayServer) {
            "Select a main server before configuring Relay."
        }

        val mainCandidate = current.copy(
            hasRelay = true,
            relayIp = relayIp.trim(),
            relayUsername = relayUsername.trim(),
            relayPassword = relayPassword,
            relayPort = relayPort,
            relayReady = ready
        )
        val mainUpdate = upsertSavedServer(savedServers, mainCandidate)
        val savedMain = mainUpdate.saved
        val existingRelay = mainUpdate.servers.firstOrNull {
            it.isRelayServer && it.parentServerId == savedMain.id
        } ?: mainUpdate.servers.firstOrNull {
            it.ip.equals(relayIp.trim(), ignoreCase = true)
        }
        val mainLabel = savedMain.name.ifBlank {
            savedMain.domain.ifBlank { savedMain.ip }
        }
        val relayCandidate = (existingRelay ?: ServerInfo()).copy(
            name = existingRelay?.name?.takeIf(String::isNotBlank)
                ?: "Relay - $mainLabel",
            ip = relayIp.trim(),
            domain = "",
            directDomain = "",
            sshUsername = relayUsername.trim(),
            sshPassword = relayPassword,
            sshPort = relayPort,
            sslEmail = savedMain.sslEmail,
            panelUsername = "",
            panelPassword = "",
            marzbanTelegramChatId = "",
            marzbanTelegramBotToken = "",
            hasRelay = false,
            relayIp = "",
            relayUsername = "",
            relayPassword = "",
            relayPort = 22,
            relayReady = ready,
            isRelayServer = true,
            parentServerId = savedMain.id,
            panelName = "",
            panelUrl = "",
            installedInbounds = emptyList()
        )
        val relayUpdate = upsertSavedServer(mainUpdate.servers, relayCandidate)
        savedServers = relayUpdate.servers
        server = savedMain
        persist(savedMain)
        persistServerList()
        return relayUpdate.saved
    }

    fun disableRelay() {
        server?.copy(
            hasRelay = false,
            relayIp = "",
            relayUsername = "",
            relayPassword = "",
            relayPort = 22,
            relayReady = false
        )?.let(::saveServer)
    }

    fun markCurrentServerClean() {
        val current = server ?: return
        val cleaned = current.copy(
            panelName = "",
            panelUrl = "",
            installedInbounds = emptyList(),
            hasRelay = false,
            relayIp = "",
            relayUsername = "",
            relayPassword = "",
            relayPort = 22,
            relayReady = false
        )
        server = cleaned
        persist(cleaned)
        if (current.id.isNotBlank()) {
            savedServers = savedServers.map { saved ->
                if (saved.id == current.id) cleaned else saved
            }
            persistServerList()
        }
    }

    fun clear() {
        server = null
        savedServers = emptyList()
        preferences()?.edit()?.clear()?.apply()
    }

    fun clearSecrets() {
        server?.copy(
            sshPassword = "",
            panelPassword = "",
            marzbanTelegramBotToken = "",
            relayPassword = ""
        )?.let(::saveServer)
    }

    private fun preferences() = context?.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    private fun persist(value: ServerInfo) {
        val preferences = preferences() ?: return
        runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, encryptionKey())
            val encrypted = cipher.doFinal(value.toJson().toString().toByteArray(Charsets.UTF_8))
            preferences.edit()
                .putString(IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
                .putString(PAYLOAD, Base64.encodeToString(encrypted, Base64.NO_WRAP))
                .apply()
        }
    }

    private fun loadPersisted(): ServerInfo? {
        val preferences = preferences() ?: return null
        val iv = preferences.getString(IV, null) ?: return null
        val payload = preferences.getString(PAYLOAD, null) ?: return null
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                encryptionKey(),
                GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP))
            )
            JSONObject(
                cipher.doFinal(Base64.decode(payload, Base64.NO_WRAP)).toString(Charsets.UTF_8)
            ).toServerInfo()
        }.getOrElse {
            // A damaged current-selection payload must never erase the independent server list.
            preferences.edit().remove(IV).remove(PAYLOAD).apply()
            null
        }
    }

    private fun persistServerList() {
        val preferences = preferences() ?: return
        runCatching {
            val payload = JSONArray().apply { savedServers.forEach { put(it.toJson()) } }
                .toString().toByteArray(Charsets.UTF_8)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, encryptionKey())
            preferences.edit()
                .putString(LIST_IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
                .putString(LIST_PAYLOAD, Base64.encodeToString(cipher.doFinal(payload), Base64.NO_WRAP))
                .apply()
        }
    }

    private fun loadServerList(): List<ServerInfo> {
        val preferences = preferences() ?: return emptyList()
        val iv = preferences.getString(LIST_IV, null) ?: return emptyList()
        val payload = preferences.getString(LIST_PAYLOAD, null) ?: return emptyList()
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                encryptionKey(),
                GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP))
            )
            val array = JSONArray(
                cipher.doFinal(Base64.decode(payload, Base64.NO_WRAP)).toString(Charsets.UTF_8)
            )
            buildList {
                for (index in 0 until array.length()) add(array.getJSONObject(index).toServerInfo())
            }
        }.getOrElse { emptyList() }
    }

    private fun encryptionKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build()
            )
            generateKey()
        }
    }

    private fun ServerInfo.toJson() = JSONObject()
        .put("id", id).put("name", name).put("ip", ip).put("domain", domain)
        .put("directDomain", directDomain)
        .put("sshUsername", sshUsername).put("sshPassword", sshPassword).put("sshPort", sshPort)
        .put("sslEmail", sslEmail).put("panelUsername", panelUsername)
        .put("panelPassword", panelPassword)
        .put("marzbanTelegramChatId", marzbanTelegramChatId)
        .put("marzbanTelegramBotToken", marzbanTelegramBotToken)
        .put("ownerTelegramId", ownerTelegramId)
        .put("hasRelay", hasRelay)
        .put("relayIp", relayIp).put("relayUsername", relayUsername)
        .put("relayPassword", relayPassword).put("relayPort", relayPort)
        .put("relayReady", relayReady).put("isRelayServer", isRelayServer)
        .put("parentServerId", parentServerId)
        .put("panelName", panelName).put("panelUrl", panelUrl)
        .put("installedInbounds", JSONArray(installedInbounds))

    private fun JSONObject.toServerInfo() = ServerInfo(
        id = optString("id"), name = optString("name"),
        ip = optString("ip"), domain = optString("domain"),
        directDomain = optString("directDomain"),
        sshUsername = optString("sshUsername"), sshPassword = optString("sshPassword"),
        sshPort = optInt("sshPort", 22), sslEmail = optString("sslEmail"),
        panelUsername = optString("panelUsername"), panelPassword = optString("panelPassword"),
        marzbanTelegramChatId = optString("marzbanTelegramChatId"),
        marzbanTelegramBotToken = optString("marzbanTelegramBotToken"),
        ownerTelegramId = optString("ownerTelegramId"),
        hasRelay = optBoolean("hasRelay"), relayIp = optString("relayIp"),
        relayUsername = optString("relayUsername"), relayPassword = optString("relayPassword"),
        relayPort = optInt("relayPort", 22), relayReady = optBoolean("relayReady"),
        isRelayServer = optBoolean("isRelayServer"), parentServerId = optString("parentServerId"),
        panelName = optString("panelName"),
        panelUrl = optString("panelUrl"), installedInbounds = buildList {
            val values = optJSONArray("installedInbounds") ?: JSONArray()
            for (index in 0 until values.length()) add(values.optString(index))
        }.filter(String::isNotBlank)
    )

    private const val PREFERENCES = "moonvpn_secure_server"
    private const val KEY_ALIAS = "moonvpn_server_credentials_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV = "iv"
    private const val PAYLOAD = "payload"
    private const val LIST_IV = "server_list_iv"
    private const val LIST_PAYLOAD = "server_list_payload"
}
