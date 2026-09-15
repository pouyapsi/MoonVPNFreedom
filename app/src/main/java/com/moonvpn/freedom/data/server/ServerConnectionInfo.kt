package com.moonvpn.freedom.data.server

data class ServerConnectionInfo(
    val host: String,
    val port: Int = 22,
    val username: String,
    val password: String,
    val domain: String? = null,
    val email: String? = null,
    val panelUsername: String? = null,
    val panelPassword: String? = null,
    val marzbanTelegramChatId: String? = null,
    val marzbanTelegramBotToken: String? = null,
    val directDomain: String? = null,
    val hasRelay: Boolean = false
)
