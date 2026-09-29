package com.moonvpn.freedom.data.auth

import com.moonvpn.freedom.data.model.Constants
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

object AuthService {
    suspend fun login(identifier: String, password: String): AuthResult = request(
        path = "/v1/auth/login",
        body = JSONObject()
            .put("identifier", identifier.trim())
            .put("password", password)
    )

    suspend fun register(email: String, username: String, password: String): AuthResult = request(
        path = "/v1/auth/register",
        body = JSONObject()
            .put("email", email.trim())
            .put("username", username.trim())
            .put("password", password)
    )

    suspend fun verifyEmail(email: String, code: String): AuthResult = request(
        path = "/v1/auth/verify-email",
        body = JSONObject().put("email", email.trim()).put("code", code.trim())
    )

    suspend fun resendCode(email: String): AuthResult = request(
        path = "/v1/auth/resend-code",
        body = JSONObject().put("email", email.trim())
    )

    private suspend fun request(path: String, body: JSONObject): AuthResult = withContext(Dispatchers.IO) {
        runCatching {
            val connection = (URL(Constants.BACKEND_BASE_URL + path)
                .openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 25_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "application/json")
            }
            try {
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                val status = connection.responseCode
                val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                val json = JSONObject(text.ifBlank { "{}" })
                if (status !in 200..299) {
                    return@runCatching AuthResult.Failed(
                        json.optString("detail").takeIf(String::isNotBlank)
                            ?: "Account server returned HTTP $status.",
                        status
                    )
                }
                if (json.optString("status") == "verification_required") {
                    return@runCatching AuthResult.PendingVerification(
                        email = json.getString("email"),
                        expiresInMinutes = json.optInt("expires_in_minutes", 15)
                    )
                }
                AuthResult.Success(
                    AuthResponse(
                        token = json.getString("token"),
                        userId = json.getString("user_id"),
                        email = json.getString("email"),
                        username = json.getString("username"),
                        plan = json.getString("plan"),
                        expiresAt = if (json.isNull("expires_at")) null else json.getLong("expires_at"),
                        permanent = json.optBoolean("permanent"),
                        message = json.optString("message"),
                        role = json.optString("role", "user")
                    )
                )
            } finally {
                connection.disconnect()
            }
        }.getOrElse { error ->
            AuthResult.Failed(error.message ?: "Could not connect to the account server.")
        }
    }
}
