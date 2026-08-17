package com.moonvpn.freedom.provisioning

import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.server.ServerConnectionInfo

class RemotePortService(
    private val executor: SshCommandExecutor = SshCommandExecutor()
) {
    suspend fun allocate(server: ServerConnectionInfo, count: Int): List<Int> {
        val result = executor.executeDetailed(
            server,
            "ss -H -lntu | awk '{print ${'$'}5}' | sed 's/.*://' | grep -E '^[0-9]+${'$'}' || true"
        )
        check(result.success) { result.error ?: result.stderr }
        val occupied = result.stdout.lineSequence().mapNotNull { it.trim().toIntOrNull() }.toSet()
        return SecurePortAllocator.allocate(count, occupied)
    }
}
