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
            "Official database migration documented by PasarGuard.", true)
    )

    fun route(source: PanelType, target: PanelType): MigrationRoute? =
        routes.firstOrNull { it.source == source && it.target == target }
}
