package com.moonvpn.freedom.data.remote

import com.moonvpn.freedom.data.model.Constants
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object TelegramNotifier {

    suspend fun sendVpsOrderNotification(
        userEmail: String,
        paymentType: String,
        txHash: String
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val message = """
                🛒 *New VPS Order Received!*
                --------------------------------
                📧 *Email:* `$userEmail`
                💳 *Payment:* $paymentType
                🔗 *TXID:* `$txHash`
                --------------------------------
                ⚡️ _Please verify payment and issue VPS._
            """.trimIndent()

            val encodedMessage = URLEncoder.encode(message, "UTF-8")
            val urlString = "https://api.telegram.org/bot${Constants.TELEGRAM_BOT_TOKEN}/sendMessage?chat_id=${Constants.TELEGRAM_CHAT_ID}&text=$encodedMessage&parse_mode=Markdown"

            val url = URL(urlString)
            val connection = url.openConnection() as HttpURLConnection
            connection.requestMethod = "GET"
            connection.connectTimeout = 10000
            connection.readTimeout = 10000

            val responseCode = connection.responseCode
            connection.disconnect()

            responseCode in 200..299
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }
}