package com.moonvpn.freedom.data.repository

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.moonvpn.freedom.data.model.ServerInfo
import com.moonvpn.freedom.data.model.PanelNodeInfo
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONObject
import org.json.JSONArray
import java.util.UUID

/**
 * In-memory compatibility store used by the current Compose wizard.
 * SSH passwords must not be written to ordinary preferences or backups.
 */
object ServerRepository {
    private var server: ServerInfo? = null
    private var savedServers: List<ServerInfo> = emptyList()
    private var context: Context? = null

    fun initialize(value: Context) {
        context = value.applicationContext
        server = loadPersisted()
        savedServers = loadServerList()
    }

    fun saveServer(value: ServerInfo) {
        server = value
        persist(value)
    }

    fun getServer(): ServerInfo? = server

    fun listServers(): List<ServerInfo> = savedServers

    fun selectServer(id: String): ServerInfo? = savedServers.firstOrNull { it.id == id }
        ?.also { server = it; persist(it) }

    fun saveCurrentToList(
        panelName: String,
        panelUrl: String,
        installedInbounds: List<String>,
        displayName: String = ""
    ): ServerInfo {
        val current = checkNotNull(server) { "No server is available to save." }
        val stableId = current.id.ifBlank {
            savedServers.firstOrNull { it.ip == current.ip }?.id ?: UUID.randomUUID().toString()
        }
        val saved = current.copy(
            id = stableId,
            name = displayName.trim().ifBlank { current.name.ifBlank { current.domain.ifBlank { current.ip } } },
            panelName = panelName,
            panelUrl = panelUrl,
            installedInbounds = installedInbounds.distinct()
        )
        savedServers = savedServers.filterNot { it.id == stableId || it.ip == saved.ip } + saved
        server = saved
        persist(saved)
        persistServerList()
        return saved
    }

    fun saveCurrentToList(
        displayName: String = ""
    ): ServerInfo {
        val current = checkNotNull(server) { "No server is available to save." }
        return saveCurrentToList(
            panelName = current.panelName,
            panelUrl = current.panelUrl,
            installedInbounds = current.installedInbounds,
            displayName = displayName.ifBlank { current.name }
        )
    }

    fun removeServer(id: String) {
        val removed = savedServers.firstOrNull { it.id == id }
        savedServers = savedServers.filterNot { it.id == id }
        persistServerList()
        if (
            server?.id == id ||
            (removed != null && server?.ip == removed.ip && server?.domain == removed.domain)
        ) {
            server = null
            preferences()?.edit()?.remove(IV)?.remove(PAYLOAD)?.commit()
        }
    }

    /** Starts a genuinely new form while preserving the encrypted saved-server list. */
    fun beginNewServer() {
        server = null
        preferences()?.edit()?.remove(IV)?.remove(PAYLOAD)?.commit()
    }

    fun addPanelNode(node: PanelNodeInfo): ServerInfo {
        val current = checkNotNull(server) { "Select the panel server first." }
        val updated = current.copy(
            panelNodes = current.panelNodes
                .filterNot { it.id == node.id || it.address == node.address || it.name == node.name } + node
        )
        server = updated
        persist(updated)
        savedServers = savedServers.map { saved ->
            if (saved.id == updated.id || saved.ip == updated.ip) updated else saved
        }
        persistServerList()
        return updated
    }

    fun updateRelay(
        relayIp: String,
        relayUsername: String,
        relayPassword: String,
        relayPort: Int
    ) {
        val current = checkNotNull(server) {
            "Main server must be saved before relay configuration."
        }

        saveServer(current.copy(
            hasRelay = true,
            relayIp = relayIp,
            relayUsername = relayUsername,
            relayPassword = relayPassword,
            relayPort = relayPort
        ))
    }

    fun disableRelay() {
        server?.copy(
            hasRelay = false,
            relayIp = "",
            relayUsername = "",
            relayPassword = "",
            relayPort = 22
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
            relayPort = 22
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
            preferences.edit().clear().apply()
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
                .commit()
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
        .put("sshUsername", sshUsername).put("sshPassword", sshPassword).put("sshPort", sshPort)
        .put("sslEmail", sslEmail).put("panelUsername", panelUsername)
        .put("panelPassword", panelPassword).put("hasRelay", hasRelay)
        .put("relayIp", relayIp).put("relayUsername", relayUsername)
        .put("relayPassword", relayPassword).put("relayPort", relayPort)
        .put("panelName", panelName).put("panelUrl", panelUrl)
        .put("installedInbounds", JSONArray(installedInbounds))
        .put("panelNodes", JSONArray().apply { panelNodes.forEach { put(it.toJson()) } })

    private fun PanelNodeInfo.toJson() = JSONObject()
        .put("id", id).put("name", name).put("address", address)
        .put("sshUsername", sshUsername).put("sshPassword", sshPassword)
        .put("sshPort", sshPort).put("servicePort", servicePort)
        .put("apiPort", apiPort).put("coreConfigId", coreConfigId)
        .put("status", status)

    private fun JSONObject.toServerInfo() = ServerInfo(
        id = optString("id"), name = optString("name"),
        ip = optString("ip"), domain = optString("domain"),
        sshUsername = optString("sshUsername"), sshPassword = optString("sshPassword"),
        sshPort = optInt("sshPort", 22), sslEmail = optString("sslEmail"),
        panelUsername = optString("panelUsername"), panelPassword = optString("panelPassword"),
        hasRelay = optBoolean("hasRelay"), relayIp = optString("relayIp"),
        relayUsername = optString("relayUsername"), relayPassword = optString("relayPassword"),
        relayPort = optInt("relayPort", 22), panelName = optString("panelName"),
        panelUrl = optString("panelUrl"), installedInbounds = buildList {
            val values = optJSONArray("installedInbounds") ?: JSONArray()
            for (index in 0 until values.length()) add(values.optString(index))
        }.filter(String::isNotBlank), panelNodes = buildList {
            val values = optJSONArray("panelNodes") ?: JSONArray()
            for (index in 0 until values.length()) {
                val value = values.optJSONObject(index) ?: continue
                add(
                    PanelNodeInfo(
                        id = value.optString("id"),
                        name = value.optString("name"),
                        address = value.optString("address"),
                        sshUsername = value.optString("sshUsername"),
                        sshPassword = value.optString("sshPassword"),
                        sshPort = value.optInt("sshPort", 22),
                        servicePort = value.optInt("servicePort", 62050),
                        apiPort = value.optInt("apiPort", 62051),
                        coreConfigId = value.optInt("coreConfigId", 1),
                        status = value.optString("status", "registered")
                    )
                )
            }
        }.filter { it.id.isNotBlank() && it.address.isNotBlank() }
    )

    private const val PREFERENCES = "moonvpn_secure_server"
    private const val KEY_ALIAS = "moonvpn_server_credentials_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV = "iv"
    private const val PAYLOAD = "payload"
    private const val LIST_IV = "server_list_iv"
    private const val LIST_PAYLOAD = "server_list_payload"
}
