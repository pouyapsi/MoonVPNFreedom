package com.moonvpn.freedom.feature.vpn

import com.moonvpn.freedom.data.model.ServerInfo

object MarzbanOptimizationPolicy {
    fun appliesTo(server: ServerInfo?): Boolean = server?.panelName
        ?.trim()
        ?.equals("marzban", ignoreCase = true) == true

    fun tuningVariants(
        candidate: XrayCandidate,
        supportsMuxOverride: Boolean? = null
    ): List<XrayCandidate> = ExpandedMtuMuxTrialFactory.create(
        candidate = candidate,
        idPrefix = "marzban",
        titlePrefix = "Marzban",
        supportsMuxOverride = supportsMuxOverride
    )
}
