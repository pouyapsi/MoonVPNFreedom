package com.moonvpn.freedom.data.model

data class ServerInfo(
    val id: String = "",
    val name: String = "",
    val ip: String = "",
    val domain: String = "",
    val sshUsername: String = "",
    val sshPassword: String = "",
    val sshPort: Int = 22,
    val sslEmail: String = "",
    val panelUsername: String = "",
    val panelPassword: String = "",
    val marzbanTelegramChatId: String = "",
    val marzbanTelegramBotToken: String = "",

    val hasRelay: Boolean = false,
    val relayIp: String = "",
    val relayUsername: String = "",
    val relayPassword: String = "",
    val relayPort: Int = 22,
    val panelName: String = "",
    val panelUrl: String = "",
    val installedInbounds: List<String> = emptyList()
)
