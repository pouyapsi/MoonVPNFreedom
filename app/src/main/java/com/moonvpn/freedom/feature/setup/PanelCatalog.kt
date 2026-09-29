package com.moonvpn.freedom.feature.setup

import com.moonvpn.freedom.installer.PanelType

data class PanelCatalogEntry(
    val panel: PanelType,
    val title: String,
    val capabilities: List<String>,
    val requirements: List<String>,
    val limitations: List<String>,
    val recommended: Boolean = false,
    val rank: Int = 0,
    val stars: Int = 0,
    val recommendation: String = ""
)

object PanelCatalog {
    val activeEntries = listOf(
        PanelCatalogEntry(PanelType.HIDDIFY, "Hiddify Manager — TEST",
            listOf("Xray", "Sing-box", "Reality", "Hysteria2", "TUIC"),
            listOf("Clean Ubuntu 22.04 server"),
            listOf("Testing release; use a clean server with no other panel"),
            rank = 1,
            stars = 3,
            recommendation = "Hiddify 13 testing release"),
        PanelCatalogEntry(PanelType.THREE_X_UI, "3x-ui",
            listOf("Xray", "WireGuard", "Hysteria2", "REST API"),
            listOf("Supported Linux distribution"),
            listOf("Official documentation recommends personal use"),
            recommended = true,
            rank = 1,
            stars = 5,
            recommendation = "Recommended first for Plus users"),
        PanelCatalogEntry(PanelType.PASARGUARD, "PasarGuard",
            listOf("Xray", "WireGuard", "Hysteria2", "REST API", "Multi-node"),
            listOf("Docker-capable Linux", "Domain and SSL"),
            listOf("Owner account is finalized after installation"),
            rank = 2,
            stars = 4,
            recommendation = "Second choice"),
        PanelCatalogEntry(PanelType.MARZBAN, "Marzban",
            listOf("Xray", "REST API", "Multi-node", "VLESS / VMess / Trojan / Shadowsocks"),
            listOf("Linux VPS", "Domain and SSL"),
            emptyList(),
            rank = 3,
            stars = 3,
            recommendation = "Free entry panel")
    )

    val futureEntries = listOf(
        PanelCatalogEntry(PanelType.MARZNESHIN, "Marzneshin",
            listOf("Xray through Marznode", "Multi-node", "REST API"),
            listOf("Docker Compose", "Marznode configuration"),
            listOf("Panel and proxy node are separate components")),
        PanelCatalogEntry(PanelType.REMNAWAVE, "Remnawave",
            listOf("Xray Node", "Automatic local node", "REST API", "Subscription service"),
            listOf("Docker Compose", "2 GB RAM", "Domain and reverse proxy"),
            listOf("A dedicated node is required and MoonGate installs it automatically")),
        PanelCatalogEntry(PanelType.ALIREZA_X_UI, "Alireza X-UI",
            listOf("Xray", "REST API", "VLESS / VMess / Trojan / Shadowsocks"),
            listOf("Supported Linux distribution"),
            listOf("Upstream recommends non-production use"))
    )

    val entries = activeEntries + futureEntries

    fun entry(panel: PanelType): PanelCatalogEntry =
        checkNotNull(entries.firstOrNull { it.panel == panel })
}
