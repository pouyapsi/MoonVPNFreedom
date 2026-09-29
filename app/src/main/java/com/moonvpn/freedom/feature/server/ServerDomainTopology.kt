package com.moonvpn.freedom.feature.server

import com.moonvpn.freedom.data.model.ServerInfo

internal enum class ServerDomainRole { DIRECT, RELAY }

internal data class ServerDomainEndpoint(
    val role: ServerDomainRole,
    val domain: String,
    val expectedAddress: String
)

internal data class ServerDomainTopology(
    val direct: List<ServerDomainEndpoint>,
    val relay: List<ServerDomainEndpoint>
) {
    val all: List<ServerDomainEndpoint> = direct + relay
}

/**
 * Validates route domains without changing panel, Relay, DNS or saved state.
 * Keeping this planner pure makes the later server transaction independently testable.
 */
internal object ServerDomainTopologyPlanner {
    private val domainPattern = Regex(
        "^(?=.{1,253}$)(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,63}$"
    )

    fun create(
        server: ServerInfo,
        requestedDirect: Collection<String>,
        requestedRelay: Collection<String>
    ): Result<ServerDomainTopology> = runCatching {
        require(!server.isRelayServer) { "Select the main server to manage route domains." }
        val direct = normalize(requestedDirect)
        val relay = normalize(requestedRelay)
        require(direct.all(domainPattern::matches)) { "One or more direct domains are invalid." }
        require(relay.all(domainPattern::matches)) { "One or more Relay domains are invalid." }
        require((direct intersect relay.toSet()).isEmpty()) {
            "A domain cannot be assigned to both the direct and Relay routes."
        }
        val primary = normalize(server.domain)
        require(primary !in direct) { "The primary panel domain is already a direct or Relay route." }
        require(primary !in relay) { "The primary panel domain is already a direct or Relay route." }
        require(server.directDomain.trim().lowercase().trimEnd('.') !in relay) {
            "The existing direct domain cannot be assigned to Relay."
        }
        if (relay.isNotEmpty()) {
            require(server.hasRelay && server.relayIp.isNotBlank()) {
                "Configure and save Relay before adding Relay domains."
            }
        }
        ServerDomainTopology(
            direct = direct.map { ServerDomainEndpoint(ServerDomainRole.DIRECT, it, server.ip) },
            relay = relay.map { ServerDomainEndpoint(ServerDomainRole.RELAY, it, server.relayIp) }
        )
    }

    private fun normalize(values: Collection<String>): List<String> = values
        .map(::normalize)
        .filter(String::isNotBlank)
        .distinct()

    private fun normalize(value: String): String = value.trim().trimEnd('.').lowercase()
}
