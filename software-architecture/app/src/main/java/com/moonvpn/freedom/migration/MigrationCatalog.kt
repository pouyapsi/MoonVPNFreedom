package com.moonvpn.freedom.migration

import com.moonvpn.freedom.installer.PanelType

enum class MigrationInput { BACKUP_FILE, LIVE_API }

data class MigrationRoute(
    val source: PanelType,
    val target: PanelType,
    val input: MigrationInput,
    val description: String,
    val automated: Boolean
)

object MigrationCatalog {
    val routes = listOf(
        MigrationRoute(PanelType.MARZBAN, PanelType.PASARGUARD, MigrationInput.BACKUP_FILE,
            "Official database migration documented by PasarGuard.", true),
        MigrationRoute(PanelType.MARZBAN, PanelType.REMNAWAVE, MigrationInput.LIVE_API,
            "Official remnawave-migrate tool.", true),
        MigrationRoute(PanelType.MARZNESHIN, PanelType.REMNAWAVE, MigrationInput.LIVE_API,
            "Official remnawave-migrate tool.", true),
        MigrationRoute(PanelType.HIDDIFY, PanelType.HIDDIFY, MigrationInput.BACKUP_FILE,
            "Official Hiddify backup restore workflow.", false)
    )

    fun route(source: PanelType, target: PanelType): MigrationRoute? =
        routes.firstOrNull { it.source == source && it.target == target }
}
