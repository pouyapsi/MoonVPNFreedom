package com.moonvpn.freedom.data.model

data class ServerInfo(
    val id: String = "",
    val name: String = "",
    val ip: String = "",
    val domain: String = "",
    val directDomain: String = "",
    val sshUsername: String = "",
    val sshPassword: String = "",
    val sshPort: Int = 22,
    val sslEmail: String = "",
    val panelUsername: String = "",
    val panelPassword: String = "",
    val marzbanTelegramChatId: String = "",
    val marzbanTelegramBotToken: String = "",
    val ownerTelegramId: String = "",

    val hasRelay: Boolean = false,
    val relayIp: String = "",
    val relayUsername: String = "",
    val relayPassword: String = "",
    val relayPort: Int = 22,
    val relayReady: Boolean = false,
    val isRelayServer: Boolean = false,
    val parentServerId: String = "",
    val panelName: String = "",
    val panelUrl: String = "",
    val subscriptionUrl: String = "",
    val installedInbounds: List<String> = emptyList(),
    // Additional route addresses. The original fields above stay unchanged for
    // backward compatibility with saved servers and older cloud records.
    val directDomains: List<String> = emptyList(),
    val relayDomains: List<String> = emptyList(),
    val relayForwardedPorts: List<Int> = emptyList()
)
