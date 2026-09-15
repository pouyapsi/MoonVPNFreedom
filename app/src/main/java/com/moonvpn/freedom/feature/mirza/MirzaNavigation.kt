package com.moonvpn.freedom.feature.mirza

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.moonvpn.freedom.data.license.LicenseRepository
import com.moonvpn.freedom.localization.localText
import com.moonvpn.freedom.navigation.Routes

// Keeps the feature route and Plus-gated menu entry out of the main navigation files.
const val MIRZA_SETUP_ROUTE = "plus_mirza_setup"

fun NavGraphBuilder.mirzaSetupRoute(navController: NavController) {
    composable(MIRZA_SETUP_ROUTE) { MirzaSetupScreen(navController) }
}

@Composable
fun MirzaSetupButton(navController: NavController) {
    val plus = LicenseRepository.isPlus()
    OutlinedButton(
        onClick = { navController.navigate(if (plus) MIRZA_SETUP_ROUTE else Routes.PlusBenefits) },
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(localText(if (plus) "نصب ربات فروش میرزا" else "🔒 ربات فروش میرزا (Plus)",
            if (plus) "Install Mirza sales bot" else "🔒 Mirza sales bot (Plus)"))
    }
}
