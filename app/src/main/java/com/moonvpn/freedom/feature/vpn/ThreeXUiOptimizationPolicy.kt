package com.moonvpn.freedom.feature.vpn

import com.moonvpn.freedom.data.model.ServerInfo

object ThreeXUiOptimizationPolicy {
    fun appliesTo(server: ServerInfo?): Boolean = normalized(server?.panelName) in
        setOf("threexui", "3xui")

    fun tuningVariants(
        candidate: XrayCandidate,
        supportsMuxOverride: Boolean? = null
    ): List<XrayCandidate> = ExpandedMtuMuxTrialFactory.create(
        candidate = candidate,
        idPrefix = "3x",
        titlePrefix = "3x-ui",
        supportsMuxOverride = supportsMuxOverride
    )

    private fun normalized(value: String?): String = value.orEmpty()
        .trim()
        .lowercase()
        .filter(Char::isLetterOrDigit)
}
