package com.moonvpn.freedom.feature.pathoptimizer.panel

import com.moonvpn.freedom.data.model.ServerInfo
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.feature.pathoptimizer.model.PanelTuningReceipt

interface PanelPathOptimizer {
    fun supports(panelName: String): Boolean

    suspend fun apply(
        serverInfo: ServerInfo,
        server: ServerConnectionInfo,
        runId: String,
        bbrAvailable: Boolean
    ): PanelTuningReceipt

    suspend fun rollback(
        serverInfo: ServerInfo,
        server: ServerConnectionInfo,
        receipt: PanelTuningReceipt
    )
}

class NoOpPanelPathOptimizer(
    private val name: String
) : PanelPathOptimizer {
    override fun supports(panelName: String): Boolean = true

    override suspend fun apply(
        serverInfo: ServerInfo,
        server: ServerConnectionInfo,
        runId: String,
        bbrAvailable: Boolean
    ): PanelTuningReceipt =
        PanelTuningReceipt(
            panelName = name,
            backupDirectory = null,
            changedItems = 0,
            message = "Host path was optimized; a version-verified Core adapter is not active for this panel yet."
        )

    override suspend fun rollback(
        serverInfo: ServerInfo,
        server: ServerConnectionInfo,
        receipt: PanelTuningReceipt
    ) = Unit
}
