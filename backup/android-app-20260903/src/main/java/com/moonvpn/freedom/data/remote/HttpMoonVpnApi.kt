package com.moonvpn.freedom.data.remote

import com.moonvpn.freedom.data.auth.AuthSessionRepository
import com.moonvpn.freedom.data.model.Constants
import com.moonvpn.freedom.data.remote.dto.LicenseResponse
import com.moonvpn.freedom.data.remote.dto.PaymentVerificationRequest
import com.moonvpn.freedom.data.remote.dto.PaymentVerificationResponse
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

class HttpMoonVpnApi : MoonVpnApi {
    override suspend fun verifyPayment(request: PaymentVerificationRequest) =
        withContext(Dispatchers.IO) {
            val body = JSONObject()
                .put("memo_tag", request.memoTag)
                .put("transaction_hash", request.transactionHash)
                .put("license_id", request.licenseId ?: JSONObject.NULL)
                .toString()
            val connection = (URL(Constants.BACKEND_BASE_URL + "/v1/plus/verify")
                .openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 12_000
                readTimeout = 25_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "application/json")
                AuthSessionRepository.authorizationHeader()?.let {
                    setRequestProperty("Authorization", it)
                }
            }
            try {
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                val status = connection.responseCode
                val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (status !in 200..299) {
                    val detail = runCatching { JSONObject(text).optString("detail") }.getOrNull()
                    return@withContext PaymentVerificationResponse(
                        false, message = detail?.takeIf(String::isNotBlank) ?: "Payment API returned HTTP $status."
                    )
                }
                val json = JSONObject(text)
                val licenseJson = json.optJSONObject("license")
                PaymentVerificationResponse(
                    verified = json.optBoolean("verified"),
                    license = licenseJson?.let {
                        LicenseResponse(
                            licenseId = it.getString("license_id"),
                            plan = it.getString("plan"),
                            active = it.getBoolean("active"),
                            expiresAt = if (it.isNull("expires_at")) null else it.getLong("expires_at")
                        )
                    },
                    message = json.optString("message").takeIf(String::isNotBlank)
                )
            } finally {
                connection.disconnect()
            }
        }
}
