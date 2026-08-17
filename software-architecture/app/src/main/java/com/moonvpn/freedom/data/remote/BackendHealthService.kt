package com.moonvpn.freedom.data.remote

import com.moonvpn.freedom.data.model.Constants
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class BackendHealth(
    val reachable: Boolean,
    val httpStatus: Int?,
    val message: String
)

class BackendHealthService {
    suspend fun check(): BackendHealth = withContext(Dispatchers.IO) {
        runCatching {
            val connection =
                (URL("${Constants.BACKEND_BASE_URL}/health").openConnection() as HttpURLConnection)
                    .apply {
                        requestMethod = "GET"
                        connectTimeout = 8_000
                        readTimeout = 8_000
                        instanceFollowRedirects = false
                        setRequestProperty("Accept", "application/json")
                    }
            try {
                val status = connection.responseCode
                BackendHealth(
                    reachable = status == HttpURLConnection.HTTP_OK,
                    httpStatus = status,
                    message =
                        if (status == HttpURLConnection.HTTP_OK) {
                            "Backend is available over HTTPS."
                        } else {
                            "Backend returned HTTP $status."
                        }
                )
            } finally {
                connection.disconnect()
            }
        }.getOrElse { error ->
            BackendHealth(
                reachable = false,
                httpStatus = null,
                message = error.message ?: "Backend health check failed."
            )
        }
    }
}
