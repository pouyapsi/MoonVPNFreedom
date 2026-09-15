package com.moonvpn.freedom.installer

import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.provisioning.InboundChoice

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
    val panelUrl: String? = null,
    val deliveryEvidence: PanelDeliveryEvidence? = null,
    val panelUsername: String? = null,
    val panelPassword: String? = null
)

data class PanelDeliveryEvidence(
    val inbounds: List<InboundChoice>,
    val hostConfigured: Boolean,
    val subscriptionFetched: Boolean,
    val endpointReachable: Boolean,
    val testUserDeleted: Boolean
)

interface PanelInstallerAdapter {
    val panel: PanelType

    suspend fun createBackup(server: ServerConnectionInfo): PanelBackup
    suspend fun install(server: ServerConnectionInfo): PanelOperationResult
    suspend fun install(
        server: ServerConnectionInfo,
        requestedInbounds: List<InboundChoice>
    ): PanelOperationResult = install(server)
    suspend fun verify(server: ServerConnectionInfo): PanelOperationResult
    suspend fun verify(
        server: ServerConnectionInfo,
        requestedInbounds: List<InboundChoice>
    ): PanelOperationResult = verify(server)
    suspend fun rollback(
        server: ServerConnectionInfo,
        backup: PanelBackup
    ): PanelOperationResult
}
