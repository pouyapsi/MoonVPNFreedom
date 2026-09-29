package com.moonvpn.freedom.provisioning

import java.net.URI

/**
 * The Relay health target must follow the installed panel URL. Panels behind
 * nginx normally use HTTPS/443, while 3x-ui intentionally uses its generated
 * HTTPS port and web path.
 */
internal data class RelayHttpsEndpoint(
    val port: Int,
    val path: String
) {
    fun publicUrl(domain: String): String = buildString {
        append("https://")
        append(domain)
        if (port != DEFAULT_HTTPS_PORT) append(":").append(port)
        append(path)
    }

    companion object {
        const val DEFAULT_HTTPS_PORT = 443
    }
}

internal object RelayHttpsEndpointResolver {
    private val safePath = Regex("^/[A-Za-z0-9._~%/-]*$")

    fun fromPanelUrl(panelUrl: String): RelayHttpsEndpoint {
        return fromUrlOrNull(panelUrl) ?: defaultEndpoint()
    }

    fun fromSubscriptionUrl(subscriptionUrl: String, expectedDomain: String): RelayHttpsEndpoint? {
        if (subscriptionUrl.isBlank()) return null
        val normalized = subscriptionUrl.trim()
        val uri = runCatching {
            URI(if (normalized.contains("://")) normalized else "https://$normalized")
        }.getOrNull() ?: return null
        if (!uri.scheme.equals("https", ignoreCase = true) ||
            !uri.host.equals(expectedDomain, ignoreCase = true)) return null
        return endpointFrom(uri)
    }

    private fun fromUrlOrNull(value: String): RelayHttpsEndpoint? {
        val normalized = value.trim()
        if (normalized.isBlank()) return null
        val uri = runCatching {
            URI(if (normalized.contains("://")) normalized else "https://$normalized")
        }.getOrNull() ?: return null
        if (!uri.scheme.equals("https", ignoreCase = true)) return null
        return endpointFrom(uri)
    }

    private fun endpointFrom(uri: URI): RelayHttpsEndpoint? {
        val port = when {
            uri.port in 1..65535 -> uri.port
            uri.port == -1 -> RelayHttpsEndpoint.DEFAULT_HTTPS_PORT
            else -> return null
        }
        val rawPath = uri.rawPath.orEmpty().ifBlank { "/" }
        val path = rawPath.takeIf(safePath::matches) ?: "/"
        return RelayHttpsEndpoint(port, path)
    }

    private fun defaultEndpoint() = RelayHttpsEndpoint(
        RelayHttpsEndpoint.DEFAULT_HTTPS_PORT,
        "/"
    )
}
