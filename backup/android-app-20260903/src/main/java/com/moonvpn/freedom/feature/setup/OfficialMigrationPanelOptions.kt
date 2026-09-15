package com.moonvpn.freedom.feature.setup

import com.moonvpn.freedom.installer.PanelType
import com.moonvpn.freedom.migration.MigrationCatalog

object OfficialMigrationPanelOptions {
    val sources: List<PanelType>
        get() = MigrationCatalog.routes
            .map { it.source }
            .distinct()

    fun targetsFor(source: PanelType?): List<PanelType> =
        if (source == null) {
            emptyList()
        } else {
            MigrationCatalog.routes
                .filter { it.source == source }
                .map { it.target }
                .distinct()
        }

    fun hasTargets(source: PanelType): Boolean =
        targetsFor(source).isNotEmpty()
}
