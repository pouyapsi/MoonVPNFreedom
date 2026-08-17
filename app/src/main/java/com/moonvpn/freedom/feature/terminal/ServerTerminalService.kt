package com.moonvpn.freedom.feature.terminal

import com.moonvpn.freedom.data.model.ServerInfo
import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.server.ServerConnectionInfo

data class ServerTerminalResult(
    val success: Boolean,
    val output: String
)

class ServerTerminalService(
    private val executor: SshCommandExecutor = SshCommandExecutor()
) {
    suspend fun run(
        server: ServerInfo,
        command: String,
        asRoot: Boolean,
        timeoutSeconds: Long = 300
    ): ServerTerminalResult {
        val normalized = command.trim()
        if (normalized.isBlank()) {
            return ServerTerminalResult(false, "No command was entered.")
        }

        val connection = server.toConnectionInfo()
        val result = if (asRoot) {
            executor.executeDetailedAsRoot(connection, normalized, timeoutSeconds)
        } else {
            executor.executeDetailed(connection, normalized, timeoutSeconds)
        }
        val output = buildString {
            appendLine("$ ${normalized}")
            appendLine("exit: ${result.exitCode ?: "none"}")
            if (result.stdout.isNotBlank()) {
                appendLine()
                appendLine(result.stdout.trimEnd())
            }
            val errorText = result.error ?: result.stderr
            if (errorText.isNotBlank()) {
                appendLine()
                appendLine(errorText.trimEnd())
            }
        }.trimEnd()
        return ServerTerminalResult(result.success, output)
    }

    private fun ServerInfo.toConnectionInfo() = ServerConnectionInfo(
        host = ip,
        port = sshPort,
        username = sshUsername,
        password = sshPassword,
        domain = domain,
        email = sslEmail,
        panelUsername = panelUsername,
        panelPassword = panelPassword
    )
}
