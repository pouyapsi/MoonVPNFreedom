package com.moonvpn.freedom.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class NavigationRoutesTest {
    @Test
    fun routeNamesAreUniqueAndNonBlank() {
        val routes = listOf(
            Routes.Splash,
            Routes.Login,
            Routes.Welcome,
            Routes.Plan,
            Routes.ServerAvailability,
            Routes.ServerSetup,
            Routes.Relay,
            Routes.RelayChoice,
            Routes.ConnectionCheck,
            Routes.PlusBenefits,
            Routes.PlusPayment,
            Routes.SetupMode,
            Routes.PanelSelection,
            Routes.InboundSelection,
            Routes.MigrationSelection,
            Routes.BackupUpload,
            Routes.SetupReview,
            Routes.InstallationPreflight,
            Routes.DeliveryReport,
            Routes.InfrastructureStore,
            Routes.ServerCleanup,
            Routes.SavedServers,
            Routes.ConfigurationCheck,
            Routes.PathOptimization,
            Routes.PanelNodes,
            Routes.SwapManagement,
            Routes.PlusDashboard
        )

        assertFalse(routes.any(String::isBlank))
        assertEquals(routes.size, routes.distinct().size)
    }
}
