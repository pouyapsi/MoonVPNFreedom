package com.moonvpn.freedom.installer

import com.moonvpn.freedom.data.ssh.CommandResult
import com.moonvpn.freedom.data.ssh.SshClient

class CommandExecutor(

    private val sshClient: SshClient

) {

    suspend fun run(

        command: String

    ): CommandResult {

        throw UnsupportedOperationException()

    }

}