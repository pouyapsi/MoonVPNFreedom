package com.moonvpn.freedom.data.sync

import com.moonvpn.freedom.data.model.ServerInfo
import org.json.JSONArray
import org.json.JSONObject

internal fun ServerInfo.toCloudJson() = JSONObject()
    .put("id", id).put("name", name).put("ip", ip).put("domain", domain)
    .put("directDomain", directDomain)
    .put("sshUsername", sshUsername).put("sshPassword", sshPassword).put("sshPort", sshPort)
    .put("sslEmail", sslEmail).put("panelUsername", panelUsername)
    .put("panelPassword", panelPassword)
    .put("marzbanTelegramChatId", marzbanTelegramChatId)
    .put("marzbanTelegramBotToken", marzbanTelegramBotToken)
    .put("ownerTelegramId", ownerTelegramId)
    .put("hasRelay", hasRelay)
    .put("relayIp", relayIp).put("relayUsername", relayUsername)
    .put("relayPassword", relayPassword).put("relayPort", relayPort)
    .put("relayReady", relayReady).put("isRelayServer", isRelayServer)
    .put("parentServerId", parentServerId)
    .put("panelName", panelName).put("panelUrl", panelUrl)
    .put("subscriptionUrl", subscriptionUrl)
    .put("installedInbounds", JSONArray(installedInbounds))
    .put("directDomains", JSONArray(directDomains))
    .put("relayDomains", JSONArray(relayDomains))
    .put("relayForwardedPorts", JSONArray(relayForwardedPorts))

internal fun JSONObject.toCloudServerInfo() = ServerInfo(
    id = optString("id"), name = optString("name"),
    ip = optString("ip"), domain = optString("domain"),
    directDomain = optString("directDomain"),
    sshUsername = optString("sshUsername"), sshPassword = optString("sshPassword"),
    sshPort = optInt("sshPort", 22), sslEmail = optString("sslEmail"),
    panelUsername = optString("panelUsername"), panelPassword = optString("panelPassword"),
    marzbanTelegramChatId = optString("marzbanTelegramChatId"),
    marzbanTelegramBotToken = optString("marzbanTelegramBotToken"),
    ownerTelegramId = optString("ownerTelegramId"),
    hasRelay = optBoolean("hasRelay"), relayIp = optString("relayIp"),
    relayUsername = optString("relayUsername"), relayPassword = optString("relayPassword"),
    relayPort = optInt("relayPort", 22), relayReady = optBoolean("relayReady"),
    isRelayServer = optBoolean("isRelayServer"), parentServerId = optString("parentServerId"),
    panelName = optString("panelName"), panelUrl = optString("panelUrl"),
    subscriptionUrl = optString("subscriptionUrl"),
    installedInbounds = buildList {
        val values = optJSONArray("installedInbounds") ?: JSONArray()
        for (index in 0 until values.length()) add(values.optString(index))
    }.filter(String::isNotBlank),
    directDomains = stringList("directDomains"),
    relayDomains = stringList("relayDomains"),
    relayForwardedPorts = intList("relayForwardedPorts")
)

private fun JSONObject.stringList(name: String): List<String> = buildList {
    val values = optJSONArray(name) ?: JSONArray()
    for (index in 0 until values.length()) add(values.optString(index))
}.filter(String::isNotBlank).distinct()

private fun JSONObject.intList(name: String): List<Int> = buildList {
    val values = optJSONArray(name) ?: JSONArray()
    for (index in 0 until values.length()) {
        values.optInt(index).takeIf { it in 1..65535 }?.let(::add)
    }
}.distinct()
