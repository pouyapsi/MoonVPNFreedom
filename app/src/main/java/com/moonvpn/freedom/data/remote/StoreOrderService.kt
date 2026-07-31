package com.moonvpn.freedom.data.remote

import com.moonvpn.freedom.data.model.Constants
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class StoreOrder(
    val id: String,
    val product: String,
    val usdPrice: Double,
    val tonUsd: Double,
    val amountTon: Double,
    val amountNanoTon: Long,
    val wallet: String,
    val memo: String,
    val status: String,
    val expiresAt: String
)

class StoreOrderService {
    suspend fun create(product: String, email: String, note: String): StoreOrder =
        request(
            path = "/v1/store/orders",
            body = JSONObject()
                .put("product", product)
                .put("email", email)
                .put("note", note)
                .toString()
        )

    suspend fun verify(orderId: String): StoreOrder =
        request("/v1/store/orders/$orderId/verify", "{}")

    private suspend fun request(path: String, body: String): StoreOrder =
        withContext(Dispatchers.IO) {
            val connection =
                (URL(Constants.BACKEND_BASE_URL + path).openConnection() as HttpURLConnection)
                    .apply {
                        requestMethod = "POST"
                        connectTimeout = 12_000
                        readTimeout = 20_000
                        doOutput = true
                        setRequestProperty("Content-Type", "application/json")
                        setRequestProperty("Accept", "application/json")
                    }
            try {
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                val status = connection.responseCode
                val stream =
                    if (status in 200..299) connection.inputStream else connection.errorStream
                val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (status !in 200..299) {
                    val detail = runCatching { JSONObject(text).optString("detail") }.getOrNull()
                    error(detail?.takeIf(String::isNotBlank) ?: "Store API returned HTTP $status.")
                }
                parse(JSONObject(text))
            } finally {
                connection.disconnect()
            }
        }

    private fun parse(json: JSONObject) = StoreOrder(
        id = json.getString("id"),
        product = json.getString("product"),
        usdPrice = json.getDouble("usd_price"),
        tonUsd = json.getDouble("ton_usd"),
        amountTon = json.getDouble("amount_ton"),
        amountNanoTon = json.getLong("amount_nano_ton"),
        wallet = json.getString("wallet"),
        memo = json.getString("memo"),
        status = json.getString("status"),
        expiresAt = json.getString("expires_at")
    )
}
