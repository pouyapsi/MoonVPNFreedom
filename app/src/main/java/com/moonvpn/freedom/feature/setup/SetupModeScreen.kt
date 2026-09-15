package com.moonvpn.freedom.feature.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.moonvpn.freedom.data.license.LicenseRepository
import com.moonvpn.freedom.navigation.Routes
import com.moonvpn.freedom.ui.components.WizardBackButton

@Composable
fun SetupModeScreen(navController: NavController) {
    val plus = LicenseRepository.isPlus()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        WizardBackButton(navController::popBackStack)
        Text(
            text = "نوع راه‌اندازی",
            style = MaterialTheme.typography.headlineSmall
        )

        Text(
            text = if (plus) {
                "پنل تازه نصب کنید یا پنل فعلی را مهاجرت دهید."
            } else {
                "نصب رایگان مرزبان در دسترس است؛ مهاجرت به Plus نیاز دارد."
            },
            modifier = Modifier.padding(top = 8.dp, bottom = 24.dp)
        )
        Button(
            onClick = {
                SetupFlowRepository.startFreshInstall()
                navController.navigate(Routes.PanelSelection)
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("نصب پنل تازه")
        }
        OutlinedButton(
            onClick = {
                if (plus) {
                    SetupFlowRepository.startMigration()
                    navController.navigate(Routes.MigrationSelection)
                } else {
                    navController.navigate(Routes.PlusBenefits)
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp)
        ) {
            Text(if (plus) "مهاجرت پنل موجود" else "🔒 مهاجرت پنل موجود (Plus)")
        }
    }
}
