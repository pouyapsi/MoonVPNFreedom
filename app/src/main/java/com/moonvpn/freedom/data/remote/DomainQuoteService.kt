package com.moonvpn.freedom.data.remote

import com.moonvpn.freedom.data.model.Constants
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class DomainQuote(
    val domainName: String,
    val providerUsdPrice: Double,
    val serviceFeeUsd: Double,
    val usdPrice: Double,
    val renewalUsdPrice: Double
)

class DomainQuoteService {
    suspend fun cheapestFor(name: String): List<DomainQuote> = withContext(Dispatchers.IO) {
        val query = URLEncoder.encode(name.trim(), Charsets.UTF_8.name())
        val connection = (URL("${Constants.BACKEND_BASE_URL}/v1/store/domain-quotes?name=$query")
            .openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12_000
            readTimeout = 25_000
            setRequestProperty("Accept", "application/json")
        }
        try {
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                val detail = runCatching { JSONObject(text).optString("detail") }.getOrNull()
                error(detail?.takeIf(String::isNotBlank) ?: "Domain pricing returned HTTP $status.")
            }
            val records = JSONArray(text)
            buildList {
                for (index in 0 until records.length()) {
                    val item = records.getJSONObject(index)
                    check(item.getString("currency") == "USD") { "Unsupported quote currency." }
                    add(DomainQuote(
                        domainName = item.getString("domain_name"),
                        providerUsdPrice = item.getDouble("provider_usd_price"),
                        serviceFeeUsd = item.getDouble("service_fee_usd"),
                        usdPrice = item.getDouble("usd_price"),
                        renewalUsdPrice = item.getDouble("renewal_usd_price")
                    ))
                }
            }
        } finally {
            connection.disconnect()
        }
    }
}
