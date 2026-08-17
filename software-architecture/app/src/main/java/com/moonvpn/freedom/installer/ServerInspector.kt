package com.moonvpn.freedom.installer

import com.moonvpn.freedom.data.ssh.SshClient

class ServerInspector(

    private val sshClient: SshClient

) {

    suspend fun inspect(): LinuxServerInfo {

        return LinuxServerInfo(

            os = "",

            version = "",

            kernel = "",

            architecture = "",

            memoryMb = 0,

            cpuCores = 0

        )

    }

}