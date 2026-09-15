package com.moonvpn.freedom.feature.testing

import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.installer.PanelInstallerAdapter
import com.moonvpn.freedom.installer.PanelOperationResult
import com.moonvpn.freedom.installer.PanelType
import com.moonvpn.freedom.provisioning.InboundChoice
import com.moonvpn.freedom.provisioning.TunnelProtocol

internal object ThreeXUiSavedPlanRepair {
    suspend fun run(
        adapter: PanelInstallerAdapter,
        connection: ServerConnectionInfo,
        records: List<String>
    ): PanelOperationResult {
        if (adapter.panel != PanelType.THREE_X_UI || records.isEmpty()) return adapter.verify(connection)
        val choices = runCatching {
            records.map { record ->
                InboundChoice(TunnelProtocol.valueOf(record.substringBefore(':')),
                    record.substringAfter(':').toInt())
            }
        }.getOrElse {
            return PanelOperationResult(false, "The saved inbound selection is invalid. Open inbound settings and save it again.")
        }
        // The selected-plan overload reconciles and verifies the recorded selection.
        return adapter.verify(connection, choices)
    }
}
