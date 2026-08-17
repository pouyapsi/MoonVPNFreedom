package com.moonvpn.freedom.data.remote

/**
 * Compatibility facade for the old order screen.
 *
 * Direct Telegram calls from an APK exposed the bot token and allowed anyone
 * to impersonate the app. Orders now fail closed until the authenticated
 * backend order endpoint is connected.
 */
object TelegramNotifier {
    suspend fun sendVpsOrderNotification(
        userEmail: String,
        paymentType: String,
        txHash: String
    ): Boolean {
        require(userEmail.isNotBlank())
        require(paymentType.isNotBlank())
        require(txHash.isNotBlank())
        return false
    }
}
