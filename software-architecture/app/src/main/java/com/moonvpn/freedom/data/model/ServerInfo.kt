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

    val hasRelay: Boolean = false,
    val relayIp: String = "",
    val relayUsername: String = "",
    val relayPassword: String = "",
    val relayPort: Int = 22,
    val panelName: String = "",
    val panelUrl: String = "",
    val installedInbounds: List<String> = emptyList(),
    val panelNodes: List<PanelNodeInfo> = emptyList()
)

data class PanelNodeInfo(
    val id: String,
    val name: String,
    val address: String,
    val sshUsername: String,
    val sshPassword: String,
    val sshPort: Int,
    val servicePort: Int,
    val apiPort: Int,
    val coreConfigId: Int,
    val status: String = "registered"
)
