package com.moonvpn.freedom.feature.account

import com.moonvpn.freedom.data.auth.AuthSessionRepository
import com.moonvpn.freedom.data.model.Constants
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal data class AccountDeletionRequest(val id: String, val createdAt: String)
internal data class AccountDeletionQueueItem(val userId: String, val email: String, val createdAt: String)

internal sealed interface AccountDeletionResult<out T> {
    data class Ok<T>(val value: T) : AccountDeletionResult<T>
    data class Error(val message: String) : AccountDeletionResult<Nothing>
}

internal object AccountDeletionRequestService {
    suspend fun current(): AccountDeletionResult<AccountDeletionRequest?> = when (
        val result = call("GET", "/v1/account/deletion-request")
    ) {
        is AccountDeletionResult.Ok -> runCatching {
            AccountDeletionResult.Ok(if (result.value.trim() == "null") null else parse(result.value))
        }.getOrElse { AccountDeletionResult.Error(it.message ?: "Could not read deletion request.") }
        is AccountDeletionResult.Error -> result
    }

    suspend fun submit(): AccountDeletionResult<AccountDeletionRequest> = when (
        val result = call("POST", "/v1/account/deletion-request")
    ) {
        is AccountDeletionResult.Ok -> runCatching {
            AccountDeletionResult.Ok(parse(result.value))
        }.getOrElse { AccountDeletionResult.Error(it.message ?: "Could not submit deletion request.") }
        is AccountDeletionResult.Error -> result
    }

    suspend fun ownerQueue(): AccountDeletionResult<List<AccountDeletionQueueItem>> = when (
        val result = call("GET", "/v1/admin/account-deletion-requests")
    ) {
        is AccountDeletionResult.Ok -> runCatching {
            val array = JSONArray(result.value)
            AccountDeletionResult.Ok(buildList {
                for (index in 0 until array.length()) {
                    val row = array.getJSONObject(index)
                    add(AccountDeletionQueueItem(row.getString("user_id"), row.getString("email"),
                        row.getString("created_at")))
                }
            })
        }.getOrElse { AccountDeletionResult.Error(it.message ?: "Could not read deletion queue.") }
        is AccountDeletionResult.Error -> result
    }

    private fun parse(text: String): AccountDeletionRequest {
        val value = JSONObject(text)
        check(value.getString("status") == "requested")
        return AccountDeletionRequest(value.getString("id"), value.getString("created_at"))
    }

    private suspend fun call(method: String, path: String): AccountDeletionResult<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val token = AuthSessionRepository.authorizationHeader()
                    ?: return@runCatching AccountDeletionResult.Error("Sign in to continue.")
                val connection = (URL(Constants.BACKEND_BASE_URL + path).openConnection() as HttpURLConnection).apply {
                    requestMethod = method
                    connectTimeout = 15_000
                    readTimeout = 25_000
                    setRequestProperty("Authorization", token)
                    setRequestProperty("Accept", "application/json")
                }
                try {
                    val status = connection.responseCode
                    val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                    val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                    if (status in 200..299) AccountDeletionResult.Ok(text)
                    else AccountDeletionResult.Error(runCatching {
                        JSONObject(text).optString("detail")
                    }.getOrNull()?.takeIf(String::isNotBlank)
                        ?: "Account server returned HTTP $status.")
                } finally {
                    connection.disconnect()
                }
            }.getOrElse { AccountDeletionResult.Error(it.message ?: "Could not reach the account server.") }
        }
}
