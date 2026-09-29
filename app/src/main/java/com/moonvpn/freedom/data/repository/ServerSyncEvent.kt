package com.moonvpn.freedom.data.repository

import com.moonvpn.freedom.data.model.ServerInfo

internal sealed interface ServerSyncEvent {
    data class Upsert(val servers: List<ServerInfo>) : ServerSyncEvent
    data class Deleted(val serverId: String) : ServerSyncEvent
}
