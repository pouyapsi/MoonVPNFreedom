package com.moonvpn.freedom.feature.pathoptimizer.model

import com.moonvpn.freedom.data.model.ServerInfo
import com.moonvpn.freedom.data.server.ServerConnectionInfo

fun ServerInfo.mainConnection(): ServerConnectionInfo =
    ServerConnectionInfo(
        host = ip.trim(),
        port = sshPort,
        username = sshUsername,
        password = sshPassword,
        domain = domain.takeIf(String::isNotBlank),
        email = sslEmail.takeIf(String::isNotBlank),
        panelUsername = panelUsername.takeIf(String::isNotBlank),
        panelPassword = panelPassword.takeIf(String::isNotBlank)
    )

fun ServerInfo.relayConnectionOrNull(): ServerConnectionInfo? {
    if (!hasRelay || relayIp.isBlank() || relayUsername.isBlank()) return null
    return ServerConnectionInfo(
        host = relayIp.trim(),
        port = relayPort,
        username = relayUsername,
        password = relayPassword
    )
}
