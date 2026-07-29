package com.moonvpn.freedom.data.ssh

sealed class SshConnectionResult {

    data object Success : SshConnectionResult()

    data class Failed(
        val message: String
    ) : SshConnectionResult()
}