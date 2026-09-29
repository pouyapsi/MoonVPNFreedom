package com.moonvpn.freedom.feature.support

import com.moonvpn.freedom.data.auth.AuthSessionRepository
import com.moonvpn.freedom.data.model.Constants
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal data class SupportMessage(val id: String, val text: String, val sender: String, val createdAt: String)
internal data class SupportThread(val userId: String, val email: String, val username: String, val lastText: String)

internal sealed interface SupportResult<out T> {
    data class Ok<T>(val value: T) : SupportResult<T>
    data class Error(val message: String) : SupportResult<Nothing>
    data object AuthenticationRequired : SupportResult<Nothing>
}

internal object SupportChatService {
    suspend fun messages(userId: String? = null): SupportResult<List<SupportMessage>> {
        val path = if (userId == null) "/v1/support/messages" else "/v1/admin/support/threads/$userId"
        when (val response = request("GET", path)) {
            is SupportResult.Ok -> return runCatching {
                val array = JSONArray(response.value)
                SupportResult.Ok<List<SupportMessage>>(buildList<SupportMessage> {
                    for (index in 0 until array.length()) {
                        val item = array.getJSONObject(index)
                        add(SupportMessage(item.getString("id"), item.getString("text"),
                            item.getString("sender"), item.getString("created_at")))
                    }
                })
            }.getOrElse { SupportResult.Error(it.message ?: "Could not read messages.") }
            is SupportResult.Error -> return SupportResult.Error(response.message)
            SupportResult.AuthenticationRequired -> return SupportResult.AuthenticationRequired
        }
    }

    suspend fun threads(): SupportResult<List<SupportThread>> {
        when (val response = request("GET", "/v1/admin/support/threads")) {
            is SupportResult.Ok -> return runCatching {
                val array = JSONArray(response.value)
                SupportResult.Ok<List<SupportThread>>(buildList<SupportThread> {
                    for (index in 0 until array.length()) {
                        val item = array.getJSONObject(index)
                        add(SupportThread(item.getString("user_id"), item.getString("email"),
                            item.getString("username"), item.getString("last_text")))
                    }
                })
            }.getOrElse { SupportResult.Error(it.message ?: "Could not read support inbox.") }
            is SupportResult.Error -> return SupportResult.Error(response.message)
            SupportResult.AuthenticationRequired -> return SupportResult.AuthenticationRequired
        }
    }

    suspend fun send(text: String, userId: String? = null): SupportResult<Unit> {
        val path = if (userId == null) "/v1/support/messages" else "/v1/admin/support/threads/$userId"
        when (val response = request("POST", path, JSONObject().put("text", text.trim()))) {
            is SupportResult.Ok -> return SupportResult.Ok(Unit)
            is SupportResult.Error -> return SupportResult.Error(response.message)
            SupportResult.AuthenticationRequired -> return SupportResult.AuthenticationRequired
        }
    }

    private suspend fun request(method: String, path: String, body: JSONObject? = null): SupportResult<String> =
        withContext(Dispatchers.IO) {
            try {
                val authorization = AuthSessionRepository.authorizationHeader()
                    ?: return@withContext SupportResult.Error("Sign in to use support chat.")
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
                    if (status in 200..299) {
                        SupportResult.Ok(text)
                    } else if (status == HttpURLConnection.HTTP_UNAUTHORIZED) {
                        AuthSessionRepository.clear()
                        SupportResult.AuthenticationRequired
                    } else {
                        SupportResult.Error(JSONObject(text.ifBlank { "{}" }).optString("detail")
                            .takeIf(String::isNotBlank) ?: "Support server returned HTTP $status.")
                    }
                } finally {
                    connection.disconnect()
                }
            } catch (error: Exception) {
                SupportResult.Error(error.message ?: "Could not reach support.")
            }
        }
}
