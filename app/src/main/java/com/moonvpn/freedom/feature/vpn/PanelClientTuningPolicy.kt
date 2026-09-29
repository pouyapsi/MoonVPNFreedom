package com.moonvpn.freedom.feature.vpn

import com.moonvpn.freedom.data.model.ServerInfo

object PanelClientTuningPolicy {
    fun tuningVariants(server: ServerInfo?, candidate: XrayCandidate): List<XrayCandidate> = when {
        PasarGuardOptimizationPolicy.appliesTo(server) ->
            PasarGuardOptimizationPolicy.tuningVariants(candidate)
        ThreeXUiOptimizationPolicy.appliesTo(server) ->
            ThreeXUiOptimizationPolicy.tuningVariants(candidate)
        MarzbanOptimizationPolicy.appliesTo(server) ->
            MarzbanOptimizationPolicy.tuningVariants(candidate)
        else -> XrayTuningPlanner.tuningVariants(candidate)
    }
}
