package com.moonvpn.freedom.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.moonvpn.freedom.feature.auth.LoginScreen
import com.moonvpn.freedom.feature.plan.PlanScreen
import com.moonvpn.freedom.feature.relay.RelayScreen
import com.moonvpn.freedom.feature.server.ServerAvailabilityScreen
import com.moonvpn.freedom.feature.splash.SplashScreen
import com.moonvpn.freedom.feature.wizard.WelcomeScreen
import com.moonvpn.freedom.ui.screens.ServerSetupScreen
import com.moonvpn.freedom.feature.relay.RelayChoiceScreen
import com.moonvpn.freedom.feature.testing.ConnectionCheckScreen
import com.moonvpn.freedom.feature.billing.PlusBenefitsScreen
import com.moonvpn.freedom.feature.billing.PlusPaymentRoute
import com.moonvpn.freedom.feature.setup.MigrationSelectionScreen
import com.moonvpn.freedom.feature.setup.PanelSelectionScreen
import com.moonvpn.freedom.feature.setup.SetupModeScreen
import com.moonvpn.freedom.feature.setup.SetupReviewScreen
import com.moonvpn.freedom.feature.installation.InstallationPreflightScreen
import com.moonvpn.freedom.feature.setup.BackupUploadScreen
import com.moonvpn.freedom.feature.setup.InboundSelectionScreen
import com.moonvpn.freedom.feature.delivery.DeliveryReportScreen
import com.moonvpn.freedom.ui.screens.BuyVpsScreen
import com.moonvpn.freedom.feature.maintenance.ServerCleanupScreen
import com.moonvpn.freedom.feature.server.SavedServersScreen
import com.moonvpn.freedom.feature.testing.ConfigurationCheckScreen
import com.moonvpn.freedom.feature.plus.PlusDashboardScreen
import com.moonvpn.freedom.feature.pathoptimizer.ui.PathOptimizationScreen
import com.moonvpn.freedom.feature.nodes.PanelNodesScreen
import com.moonvpn.freedom.feature.swap.SwapManagementScreen
import com.moonvpn.freedom.data.license.LicenseRepository

object Routes {

    const val Splash = "splash"
    const val Login = "login"
    const val Welcome = "welcome"
    const val Plan = "plan"

    const val ServerAvailability = "server_availability"
    const val ServerSetup = "server_setup"
    const val Relay = "relay"
    const val RelayChoice = "relay_choice"
    const val ConnectionCheck = "connection_check"

    const val Installation = "installation"
    const val PlusBenefits = "plus_benefits"
    const val PlusPayment = "plus_payment"
    const val SetupMode = "setup_mode"
    const val PanelSelection = "panel_selection"
    const val InboundSelection = "inbound_selection"
    const val MigrationSelection = "migration_selection"
    const val BackupUpload = "backup_upload"
    const val SetupReview = "setup_review"
    const val InstallationPreflight = "installation_preflight"
    const val DeliveryReport = "delivery_report"
    const val InfrastructureStore = "infrastructure_store"
    const val ServerCleanup = "server_cleanup"
    const val SavedServers = "saved_servers"
    const val ConfigurationCheck = "configuration_check"
    const val PathOptimization = "path_optimization"
    const val PlusDashboard = "plus_dashboard"
    const val PanelNodes = "panel_nodes"
    const val SwapManagement = "swap_management"
}

@Composable
fun Navigation(
    navController: NavHostController = rememberNavController()
) {

    NavHost(
        navController = navController,
        startDestination = Routes.Splash
    ) {

        composable(Routes.Splash) {
            SplashScreen(navController)
        }

        composable(Routes.Login) {
            LoginScreen(
                onAuthenticated = {
                    val destination = if (LicenseRepository.isPlus()) {
                        Routes.PlusDashboard
                    } else {
                        Routes.Welcome
                    }
                    navController.navigate(destination) {
                        popUpTo(Routes.Login) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            )
        }

        composable(Routes.Welcome) {
            WelcomeScreen(navController)
        }

        composable(Routes.Plan) {
            PlanScreen(navController)
        }

        composable(Routes.PlusBenefits) {
            PlusBenefitsScreen(
                onContinueToPayment = {
                    navController.navigate(Routes.PlusPayment)
                },
                onBack = navController::popBackStack
            )
        }

        composable(Routes.PlusPayment) {
            PlusPaymentRoute(
                onActivated = {
                    navController.navigate(Routes.PlusDashboard) {
                        popUpTo(Routes.PlusPayment) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            )
        }

        composable(Routes.ServerAvailability) {
            ServerAvailabilityScreen(navController)
        }

        composable(Routes.ServerSetup) {
            ServerSetupScreen(navController)
        }

        composable(Routes.Relay) {
            RelayScreen(navController)
        }
        composable(Routes.ConnectionCheck) {
            ConnectionCheckScreen(navController)
        }

        composable(Routes.RelayChoice) {
            RelayChoiceScreen(navController)
        }

        composable(Routes.SetupMode) {
            SetupModeScreen(navController)
        }

        composable(Routes.PanelSelection) {
            PanelSelectionScreen(navController)
        }

        composable(Routes.InboundSelection) {
            InboundSelectionScreen(navController)
        }

        composable(Routes.MigrationSelection) {
            MigrationSelectionScreen(navController)
        }

        composable(Routes.BackupUpload) {
            BackupUploadScreen(navController)
        }

        composable(Routes.SetupReview) {
            SetupReviewScreen(navController)
        }

        composable(Routes.InstallationPreflight) {
            InstallationPreflightScreen(navController)
        }

        composable(Routes.DeliveryReport) {
            DeliveryReportScreen(
                onBack = navController::popBackStack,
                onFinished = {
                    val destination = if (LicenseRepository.isPlus()) {
                        Routes.SavedServers
                    } else {
                        Routes.Plan
                    }
                    navController.navigate(destination) {
                        popUpTo(Routes.Plan) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            )
        }

        composable(Routes.InfrastructureStore) {
            BuyVpsScreen(
                onBackClick = navController::popBackStack,
                onOrderSubmitted = navController::popBackStack
            )
        }
        composable(Routes.ServerCleanup) {
            ServerCleanupScreen(onBack = navController::popBackStack)
        }
        composable(Routes.SavedServers) {
            SavedServersScreen(navController)
        }
        composable(Routes.ConfigurationCheck) {
            ConfigurationCheckScreen(navController)
        }
        composable(Routes.PathOptimization) {
            PathOptimizationScreen(navController)
        }
        composable(Routes.PanelNodes) {
            PanelNodesScreen(navController)
        }
        composable(Routes.SwapManagement) {
            SwapManagementScreen(navController)
        }
        composable(Routes.PlusDashboard) {
            PlusDashboardScreen(navController)
        }
    }
}
