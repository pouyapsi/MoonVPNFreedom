package com.moonvpn.freedom.data.network

object SshProbeCommand {

    fun ping(
        host: String,
        count: Int = 5
    ): String {
        val safeHost = host
            .replace("'", "")
            .replace(";", "")
            .replace("&", "")
            .replace("|", "")

        val safeCount = count.coerceIn(1, 10)

        return "ping -c $safeCount -W 2 '$safeHost'"
    }
}