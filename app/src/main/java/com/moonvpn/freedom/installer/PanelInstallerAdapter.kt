package com.moonvpn.freedom.installer

import com.moonvpn.freedom.data.server.ServerConnectionInfo

data class PanelBackup(
    val remoteArchive: String?
) {
    val exists: Boolean
        get() = remoteArchive != null
}

data class PanelOperationResult(
    val success: Boolean,
    val message: String,
    val details: String = "",
    val panelUrl: String? = null
)

interface PanelInstallerAdapter {
    val panel: PanelType

    suspend fun createBackup(server: ServerConnectionInfo): PanelBackup
    suspend fun install(server: ServerConnectionInfo): PanelOperationResult
    suspend fun verify(server: ServerConnectionInfo): PanelOperationResult
    suspend fun rollback(
        server: ServerConnectionInfo,
        backup: PanelBackup
    ): PanelOperationResult
}
