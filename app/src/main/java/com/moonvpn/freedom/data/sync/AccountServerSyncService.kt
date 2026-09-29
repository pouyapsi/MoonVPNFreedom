package com.moonvpn.freedom.data.sync

import com.moonvpn.freedom.data.auth.AuthSessionRepository
import com.moonvpn.freedom.data.model.Constants
import com.moonvpn.freedom.data.model.ServerInfo
import com.moonvpn.freedom.data.repository.ServerRepository
import com.moonvpn.freedom.data.repository.ServerSyncEvent
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

object AccountServerSyncService {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun initialize() {
        ServerRepository.setSyncListener(::onLocalChange)
        if (AuthSessionRepository.current() != null) scheduleSync()
    }

    fun scheduleSync() {
        scope.launch { synchronize() }
    }

    suspend fun synchronize(): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val snapshot = getSnapshot()
            val merged = mergeAccountServers(
                local = ServerRepository.listServers(),
                remote = snapshot.first,
                deletedIds = snapshot.second
            )
            ServerRepository.replaceFromAccount(merged.servers)
            merged.upload.forEach(::putServer)
            merged.servers.size
        }
    }

    private fun onLocalChange(event: ServerSyncEvent) {
        if (AuthSessionRepository.current() == null) return
        scope.launch {
            when (event) {
                is ServerSyncEvent.Upsert -> event.servers.forEach(::putServer)
                is ServerSyncEvent.Deleted -> deleteServer(event.serverId)
            }
        }
    }

    private fun getSnapshot(): Pair<List<ServerInfo>, Set<String>> {
        val response = request("GET", "/v1/account/server-sync")
        val servers = response.getJSONArray("servers").let { array ->
            buildList {
                for (index in 0 until array.length()) {
                    add(array.getJSONObject(index).getJSONObject("details").toCloudServerInfo())
                }
            }
        }
        val deleted = response.getJSONArray("deleted_ids").let { array ->
            buildSet { for (index in 0 until array.length()) add(array.getString(index)) }
        }
        return servers to deleted
    }

    private fun putServer(server: ServerInfo) {
        if (server.id.isBlank()) return
        request(
            method = "PUT",
            path = "/v1/account/servers/${server.id}",
            body = JSONObject().put("details", server.toCloudJson())
        )
    }

    private fun deleteServer(serverId: String) {
        if (serverId.isBlank()) return
        request("DELETE", "/v1/account/servers/$serverId")
    }

    private fun request(method: String, path: String, body: JSONObject? = null): JSONObject {
        val authorization = checkNotNull(AuthSessionRepository.authorizationHeader())
        val connection = (URL(Constants.BACKEND_BASE_URL + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15_000
            readTimeout = 25_000
            setRequestProperty("Authorization", authorization)
            setRequestProperty("Accept", "application/json")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
        }
        try {
            if (body != null) connection.outputStream.use {
                it.write(body.toString().toByteArray(Charsets.UTF_8))
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                val detail = runCatching { JSONObject(text).optString("detail") }.getOrNull()
                error(detail?.takeIf(String::isNotBlank) ?: "Server sync returned HTTP $status.")
            }
            return JSONObject(text.ifBlank { "{}" })
        } finally {
            connection.disconnect()
        }
    }
}
