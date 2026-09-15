package com.moonvpn.freedom.provisioning

/** Literal IPv4 only: no DNS lookup and no URL/shell syntax accepted. */
object ServerIpEndpoint {
    fun isIpv4(value: String): Boolean {
        val parts = value.split('.')
        return parts.size == 4 && parts.all { part ->
            part.isNotEmpty() && part.length <= 3 &&
                part.all { it in '0'..'9' } &&
                (part.length == 1 || part.first() != '0') &&
                part.toIntOrNull() in 0..255
        }
    }

    fun isSelected(serverIp: String, domain: String): Boolean =
        isIpv4(domain.trim()) && domain.trim() == serverIp.trim()
}
