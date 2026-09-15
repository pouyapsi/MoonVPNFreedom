package com.moonvpn.freedom.data.repository

import com.moonvpn.freedom.data.model.ServerInfo
import java.util.UUID

internal data class SavedServerListUpdate(
    val servers: List<ServerInfo>,
    val saved: ServerInfo
)

internal fun upsertSavedServer(
    existing: List<ServerInfo>,
    candidate: ServerInfo,
    createId: () -> String = { UUID.randomUUID().toString() }
): SavedServerListUpdate {
    val stableId = candidate.id
        .takeIf { id -> existing.any { it.id == id } }
        ?: existing.firstOrNull { it.ip.equals(candidate.ip, ignoreCase = true) }?.id
        ?: createId()
    val saved = candidate.copy(id = stableId)
    return SavedServerListUpdate(
        servers = existing
            .filterNot { it.id == stableId || it.ip.equals(saved.ip, ignoreCase = true) }
            .plus(saved),
        saved = saved
    )
}
