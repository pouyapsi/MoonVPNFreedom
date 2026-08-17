package com.moonvpn.freedom.data.network

data class SshConnectionState(
    val status: SshConnectionStatus =
        SshConnectionStatus.UNKNOWN,
    val message: String? = null
)