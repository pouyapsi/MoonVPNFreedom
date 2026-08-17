package com.moonvpn.freedom.feature.pathoptimizer.panel

object PanelPathOptimizerRegistry {
    private val pasarguard = PasarguardPathOptimizer()

    fun forPanel(panelName: String): PanelPathOptimizer =
        if (pasarguard.supports(panelName)) {
            pasarguard
        } else {
            NoOpPanelPathOptimizer(panelName.ifBlank { "Unknown panel" })
        }
}
