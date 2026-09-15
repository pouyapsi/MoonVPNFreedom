package com.moonvpn.freedom.feature.setup

import com.moonvpn.freedom.provisioning.DualDomainConnectionPolicy

data class ServerSetupInput(
    val serverIp: String,
    val domain: String,
    val sslEmail: String,
    val sshUsername: String,
    val sshPassword: String,
    val sshPort: String,
    val panelUsername: String,
    val panelPassword: String,
    val relayEnabled: Boolean,
    val relayIp: String = "",
    val relayUsername: String = "",
    val relayPassword: String = "",
    val relayPort: String = "22",
    val directDomain: String = ""
)

object ServerSetupValidator {
    private val hostPattern = Regex(
        "^(?=.{1,253}$)(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,63}$"
    )
    private val emailPattern =
        Regex("^[A-Za-z0-9.!#$%&'*+/=?^_`{|}~-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,63}$")
    private val panelUserPattern = Regex("^[A-Za-z0-9_.@-]{3,32}$")

    fun errors(input: ServerSetupInput): List<String> = buildList {
        addAll(serverOnlyErrors(input))
        if (!hostPattern.matches(input.domain.trim().lowercase())) {
            add("A valid public domain is required.")
        }
        if (!emailPattern.matches(input.sslEmail.trim())) add("A valid SSL email is required.")
        if (!panelUserPattern.matches(input.panelUsername.trim())) {
            add("Panel username must contain 3-32 safe characters.")
        }
        if (input.panelPassword.length < 12) {
            add("Panel password must contain at least 12 characters.")
        }
    }

    /** Allows a VPS to be stored securely before a panel or domain is chosen. */
    fun serverOnlyErrors(input: ServerSetupInput): List<String> = buildList {
        if (input.serverIp.isBlank()) add("Server address is required.")
        DualDomainConnectionPolicy.optionalDomainError(input.domain, input.directDomain)?.let(::add)
        if (input.sshUsername.isBlank()) add("SSH username is required.")
        if (input.sshPassword.isBlank()) add("SSH password is required.")
        if (!validPort(input.sshPort)) add("SSH port must be between 1 and 65535.")
        if (input.relayEnabled) {
            if (input.relayIp.isBlank()) add("Relay address is required.")
            if (input.relayUsername.isBlank()) add("Relay SSH username is required.")
            if (input.relayPassword.isBlank()) add("Relay SSH password is required.")
            if (!validPort(input.relayPort)) add("Relay port must be between 1 and 65535.")
        }
    }

    private fun validPort(value: String): Boolean =
        value.toIntOrNull() in 1..65535
}
