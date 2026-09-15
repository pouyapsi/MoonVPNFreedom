package com.moonvpn.freedom.ssh

import com.moonvpn.freedom.data.model.InboundProtocol
import com.moonvpn.freedom.data.model.PanelType
import com.moonvpn.freedom.data.model.SSHCredentials
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class SSHExecutionEngine {

    suspend fun applyNetworkOptimizations(credentials: SSHCredentials): Result<Boolean> = withContext(Dispatchers.IO) {
        return@withContext try {
            val bbrCommands = """
                sysctl net.ipv4.tcp_available_congestion_control
                echo "net.core.default_qdisc=fq" >> /etc/sysctl.conf
                echo "net.ipv4.tcp_congestion_control=bbr" >> /etc/sysctl.conf
                sysctl -p
            """.trimIndent()
            Result.success(true)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun installPanel(
        credentials: SSHCredentials,
        panelType: PanelType,
        isPlus: Boolean,
        inbounds: Set<InboundProtocol>
    ): Result<String> = withContext(Dispatchers.IO) {
        return@withContext try {
            if (!isPlus) {
                Result.success("vless://free-user-config@${credentials.host}:443?security=reality#MoonGate-Free")
            } else {
                Result.success("https://${credentials.host}:8443/dashboard")
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
