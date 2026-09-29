package com.moonvpn.freedom.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.moonvpn.freedom.feature.language.LanguageScreen
import com.moonvpn.freedom.feature.relay.RelayScreen
import com.moonvpn.freedom.feature.server.ServerAvailabilityScreen
import com.moonvpn.freedom.feature.splash.SplashScreen
import com.moonvpn.freedom.feature.wizard.WelcomeScreen
import com.moonvpn.freedom.ui.screens.ServerSetupScreen
import com.moonvpn.freedom.feature.relay.RelayChoiceScreen
import com.moonvpn.freedom.feature.testing.ConnectionCheckScreen
import com.moonvpn.freedom.feature.billing.PlusBenefitsScreen
import com.moonvpn.freedom.feature.billing.PlusAccessGate
import com.moonvpn.freedom.feature.billing.PlusPaymentRoute
import com.moonvpn.freedom.feature.auth.AccountLoginScreen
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
import com.moonvpn.freedom.feature.server.ServerSettingsScreen
import com.moonvpn.freedom.feature.testing.ConfigurationCheckScreen
import com.moonvpn.freedom.feature.plus.PlusDashboardScreen
import com.moonvpn.freedom.feature.swap.SwapManagementScreen
import com.moonvpn.freedom.feature.terminal.ServerTerminalScreen
import com.moonvpn.freedom.feature.mirza.mirzaSetupRoute
import com.moonvpn.freedom.feature.vpn.AutomaticVpnScreen
import com.moonvpn.freedom.feature.vpn.SmartVpnScreen
import com.moonvpn.freedom.feature.support.SupportChatScreen
import com.moonvpn.freedom.feature.account.AccountDeletionScreen

object Routes {

    const val Splash = "splash"
    const val Language = "language"
    const val Welcome = "welcome"
    const val Plan = "plan"

    const val ServerAvailability = "server_availability"
    const val ServerSetup = "server_setup"
    const val Relay = "relay"
    const val RelayChoice = "relay_choice"
    const val ConnectionCheck = "connection_check"

    const val Installation = "installation"
    const val PlusBenefits = "plus_benefits"
    const val AccountLogin = "account_login"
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
    const val ServerSettings = "server_settings"
    const val ConfigurationCheck = "configuration_check"
    const val AutomaticVpn = "automatic_vpn"
    const val SmartVpn = "smart_vpn"
    const val PlusDashboard = "plus_dashboard"
    const val SwapManagement = "swap_management"
    const val ServerTerminal = "server_terminal"
    const val SupportChat = "support_chat"
    const val AccountDeletion = "account_deletion"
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

        composable(Routes.Language) {
            LanguageScreen(navController)
        }

        composable(Routes.Welcome) {
            WelcomeScreen(navController)
        }

        composable(Routes.Plan) {
            PlusDashboardScreen(navController)
        }

        composable(Routes.PlusBenefits) {
            PlusBenefitsScreen(
                onContinueToLogin = {
                    navController.navigate(Routes.AccountLogin)
                },
                onBack = navController::popBackStack
            )
        }

        composable(Routes.AccountLogin) {
            AccountLoginScreen(
                onAuthenticated = { hasPlus ->
                    val destination = if (hasPlus) Routes.PlusDashboard else Routes.PlusPayment
                    navController.navigate(destination) {
                        popUpTo(Routes.PlusBenefits)
                        launchSingleTop = true
                    }
                },
                onBack = navController::popBackStack
            )
        }

        composable(Routes.PlusPayment) {
            PlusPaymentRoute(
                onActivated = {
                    navController.navigate(Routes.PlusDashboard) {
                        popUpTo(Routes.PlusBenefits) { inclusive = true }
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
            PlusAccessGate(navController, "Relay") { RelayScreen(navController) }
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
            PlusAccessGate(navController, "انتخاب Inbound") {
                InboundSelectionScreen(navController)
            }
        }

        composable(Routes.MigrationSelection) {
            PlusAccessGate(navController, "مهاجرت پنل") {
                MigrationSelectionScreen(navController)
            }
        }

        composable(Routes.BackupUpload) {
            PlusAccessGate(navController, "مهاجرت و بازیابی Backup") {
                BackupUploadScreen(navController)
            }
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
                onUpgrade = { navController.navigate(Routes.PlusBenefits) },
                onFinished = {
                    navController.navigate(Routes.PlusDashboard) {
                        popUpTo(Routes.ServerAvailability) { inclusive = true }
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
            PlusAccessGate(navController, "پاک‌سازی برنامه‌های سرور") {
                ServerCleanupScreen(onBack = navController::popBackStack)
            }
        }
        composable(Routes.SavedServers) {
            PlusAccessGate(navController, "مدیریت سرورهای ذخیره‌شده") {
                SavedServersScreen(navController)
            }
        }
        composable(Routes.ServerSettings) {
            PlusAccessGate(navController, "تنظیمات سرور، دامنه و Inbound") {
                ServerSettingsScreen(navController)
            }
        }
        composable(Routes.ConfigurationCheck) {
            PlusAccessGate(navController, "بررسی و بهینه‌سازی کانفیگ‌ها") {
                ConfigurationCheckScreen(navController)
            }
        }
        composable(Routes.AutomaticVpn) {
            PlusAccessGate(navController, "VPN داخلی و انتخاب خودکار") {
                AutomaticVpnScreen(navController)
            }
        }
        composable(Routes.SmartVpn) {
            PlusAccessGate(navController, "VPN هوشمند گوشی") {
                SmartVpnScreen(navController)
            }
        }
        composable(Routes.PlusDashboard) {
            PlusDashboardScreen(navController)
        }
        mirzaSetupRoute(navController)
        composable(Routes.SwapManagement) {
            PlusAccessGate(navController, "مدیریت Swap") {
                SwapManagementScreen(navController)
            }
        }
        composable(Routes.ServerTerminal) {
            PlusAccessGate(navController, "ترمینال سرور") {
                ServerTerminalScreen(navController)
            }
        }
        composable(Routes.SupportChat) {
            SupportChatScreen(navController)
        }
        composable(Routes.AccountDeletion) {
            AccountDeletionScreen(navController)
        }
    }
}
