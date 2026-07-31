package com.moonvpn.freedom.feature.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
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
            text = if (plus) "نوع راه‌اندازی" else "راه‌اندازی رایگان",
            style = MaterialTheme.typography.headlineSmall
        )

        if (!plus) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 20.dp)
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Text("تنظیمات ثابت پلن رایگان")
                    Text(
                        text = "مرزبان، یک Inbound، یک Host، سه IP و حداکثر هفت روز اعتبار.",
                        modifier = Modifier.padding(top = 8.dp)
                    )
                    Button(
                        onClick = {
                            SetupFlowRepository.startFreeInstall()
                            navController.navigate(Routes.SetupReview)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 16.dp)
                    ) {
                        Text("تأیید و ادامه")
                    }
                }
            }
            return@Column
        }

        Text(
            text = "می‌خواهید پنل تازه نصب شود یا پنل فعلی را مهاجرت دهید؟",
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
                SetupFlowRepository.startMigration()
                navController.navigate(Routes.MigrationSelection)
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp)
        ) {
            Text("مهاجرت پنل موجود")
        }
    }
}
