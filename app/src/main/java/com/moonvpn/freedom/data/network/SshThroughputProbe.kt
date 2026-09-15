package com.moonvpn.freedom.data.network

import com.moonvpn.freedom.data.server.ServerConnectionInfo

data class SshThroughputSample(val downloadKbps: Double?, val uploadKbps: Double?)

class SshThroughputProbe {
    suspend fun sample(server: ServerConnectionInfo): SshThroughputSample =
        SshTransferProbe().sample(server)
}
