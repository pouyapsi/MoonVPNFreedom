package com.moonvpn.freedom.data.sync

import com.moonvpn.freedom.data.model.ServerInfo

internal data class AccountServerMerge(
    val servers: List<ServerInfo>,
    val upload: List<ServerInfo>
)

internal fun mergeAccountServers(
    local: List<ServerInfo>,
    remote: List<ServerInfo>,
    deletedIds: Set<String>
): AccountServerMerge {
    val remoteById = remote.associateBy(ServerInfo::id)
    val localActive = local.filter { it.id.isNotBlank() && it.id !in deletedIds }
    val merged = buildList {
        localActive.forEach { add(remoteById[it.id] ?: it) }
        remote.filter { candidate -> none { it.id == candidate.id } }.forEach(::add)
    }
    return AccountServerMerge(
        servers = merged,
        upload = localActive.filter { it.id !in remoteById }
    )
}
