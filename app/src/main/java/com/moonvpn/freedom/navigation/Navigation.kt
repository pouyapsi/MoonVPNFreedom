package com.moonvpn.freedom.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.moonvpn.freedom.feature.language.LanguageScreen
import com.moonvpn.freedom.feature.plan.PlanScreen
import com.moonvpn.freedom.feature.relay.RelayScreen
import com.moonvpn.freedom.feature.server.ServerAvailabilityScreen
import com.moonvpn.freedom.feature.splash.SplashScreen
import com.moonvpn.freedom.feature.wizard.WelcomeScreen
import com.moonvpn.freedom.ui.screens.ServerSetupScreen
import com.moonvpn.freedom.feature.relay.RelayChoiceScreen
import com.moonvpn.freedom.feature.testing.ConnectionCheckScreen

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
            PlanScreen(navController)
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
    }
}