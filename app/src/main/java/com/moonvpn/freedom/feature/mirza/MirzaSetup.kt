package com.moonvpn.freedom.feature.mirza

import com.moonvpn.freedom.data.server.ServerConnectionInfo

// Not a data class: generated toString() must never include SSH/bot passwords.
class MirzaSetup(
    val host: String = "",
    val port: String = "22",
    val password: String = "",
    val domain: String = "",
    val token: String = "",
    val adminId: String = ""
) {
    fun connection() = ServerConnectionInfo(host.trim(), port.toInt(), "root", password)
    override fun toString() = "MirzaSetup(<private>)"
}

object MirzaValidation {
    private val domain = Regex("(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,63}")
    fun error(value: MirzaSetup): String? = when {
        !validIp(value.host.trim()) -> "SERVER_IP"
        value.port.toIntOrNull() !in 1..65535 -> "SSH_PORT"
        value.password.isBlank() -> "SSH_PASSWORD"
        value.domain.trim().length > 253 || !domain.matches(value.domain.trim().lowercase()) -> "DOMAIN"
        !Regex("[0-9]{8,10}:[A-Za-z0-9_-]{35}").matches(value.token.trim()) -> "TOKEN_FORMAT"
        !Regex("[1-9][0-9]{0,15}").matches(value.adminId.trim()) -> "ADMIN_ID"
        else -> null
    }

    private fun validIp(value: String): Boolean {
        val parts = value.split('.')
        return parts.size == 4 && parts.all {
            it.matches(Regex("0|[1-9][0-9]{0,2}")) && it.toIntOrNull() in 0..255
        } && parts.first().toInt() in 1..223 && parts.first() != "127"
    }
}

data class MirzaResult(
    val state: String,
    val code: String = "",
    val stage: String = "",
    val bot: String = ""
) {
    val botUrl: String? get() = bot.takeIf { Regex("[A-Za-z0-9_]{5,32}").matches(it) }?.let { "https://t.me/$it" }
}
