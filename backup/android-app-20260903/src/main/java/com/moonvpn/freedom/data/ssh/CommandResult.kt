package com.moonvpn.freedom.data.ssh

data class CommandResult(

    val exitCode: Int,

    val stdout: String,

    val stderr: String

) {

    val success: Boolean
        get() = exitCode == 0

}