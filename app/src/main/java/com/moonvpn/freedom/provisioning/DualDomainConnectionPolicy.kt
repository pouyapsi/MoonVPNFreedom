package com.moonvpn.freedom.provisioning

enum class DomainConnectionRoute { PRIMARY, DIRECT }

data class DomainConnectionEndpoint(
    val route: DomainConnectionRoute,
    val address: String,
    val tlsServerName: String
)

data class RoutedHostSetting(
    val route: DomainConnectionRoute,
    val setting: HostSetting
)

/**
 * Keeps the optional direct address separate from the panel/TLS identity.
 * After Relay is enabled, the primary domain may point to Relay while the
 * direct domain stays on the main server. Both routes still use the primary
 * domain as TLS SNI/HTTP Host so a second certificate is not required.
 */
object DualDomainConnectionPolicy {
    private val hostPattern = Regex(
        "^(?=.{1,253}$)(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,63}$"
    )

    fun optionalDomainError(primaryDomain: String, directDomain: String): String? {
        val direct = normalize(directDomain)
        if (direct.isBlank()) return null
        if (!hostPattern.matches(direct)) return "Enter a valid optional direct-connection domain."
        if (direct == normalize(primaryDomain)) {
            return "The direct-connection domain must be different from the panel/Relay domain."
        }
        return null
    }

    fun endpoints(primaryDomain: String, directDomain: String): List<DomainConnectionEndpoint> {
        val primary = normalize(primaryDomain)
        require(hostPattern.matches(primary)) { "A valid panel/Relay domain is required." }
        optionalDomainError(primary, directDomain)?.let { error -> throw IllegalArgumentException(error) }
        return buildList {
            add(DomainConnectionEndpoint(DomainConnectionRoute.PRIMARY, primary, primary))
            normalize(directDomain).takeIf(String::isNotBlank)?.let { direct ->
                add(DomainConnectionEndpoint(DomainConnectionRoute.DIRECT, direct, primary))
            }
        }
    }

    fun hostSettings(
        primaryDomain: String,
        directDomain: String,
        choices: List<InboundChoice>
    ): List<RoutedHostSetting> {
        val routes = endpoints(primaryDomain, directDomain)
        val primarySettings = HostSettingsPlanner.create(routes.first().address, choices)
        return routes.flatMap { endpoint ->
            primarySettings.map { setting ->
                RoutedHostSetting(
                    route = endpoint.route,
                    setting = setting.copy(address = endpoint.address)
                )
            }
        }
    }

    private fun normalize(value: String): String = value.trim().trimEnd('.').lowercase()
}
