package com.moonvpn.freedom.data.network

data class SshCommandResult(
    val success: Boolean,
    val exitCode: Int?,
    val stdout: String,
    val stderr: String,
    val error: String? = null
)