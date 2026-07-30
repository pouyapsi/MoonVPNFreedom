package com.moonvpn.freedom.data.ssh

data class SshConnectionState(
    val connecting: Boolean = false,
    val connected: Boolean = false,
    val message: String? = null
)