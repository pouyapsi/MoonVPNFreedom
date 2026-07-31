package com.moonvpn.freedom.feature.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.moonvpn.freedom.data.license.LicenseRepository
import androidx.navigation.NavController
import com.moonvpn.freedom.ui.components.WizardBackButton
import com.moonvpn.freedom.navigation.Routes

@Composable
fun SetupReviewScreen(navController: NavController) {
    val state = SetupFlowRepository.current()
    val plus = LicenseRepository.isPlus()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        WizardBackButton(navController::popBackStack)
        Text(
            text = "مرور انتخاب‌ها",
            style = MaterialTheme.typography.headlineSmall
        )
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 20.dp)
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("پلن: ${if (plus) "Plus" else "رایگان"}")
                Text(
                    "نوع عملیات: " +
                        if (state.mode == SetupMode.MIGRATION) {
                            "مهاجرت"
                        } else {
                            "نصب تازه"
                        }
                )
                state.sourcePanel?.let {
                    Text("پنل مبدأ: ${it.displayName()}")
                }
                state.targetPanel?.let {
                    Text("پنل مقصد: ${it.displayName()}")
                }
                if (state.inbounds.isNotEmpty()) {
                    Text(
                        "Inboundها: " + state.inbounds.joinToString {
                            "${it.protocol.title}:${it.port}"
                        }
                    )
                    Text(
                        if (state.automaticInbounds) {
                            "حالت انتخاب: پیشنهاد خودکار برای شبکه پرنوسان"
                        } else {
                            "حالت انتخاب: دستی"
                        }
                    )
                }
                if (!plus) {
                    Text("محدودیت: ۷ روز، ۳ IP، یک Inbound و یک Host")
                }
            }
        }
        Text(
            text = "مرحله بعد، آماده‌سازی امن نصب، پشتیبان‌گیری و Rollback است.",
            modifier = Modifier.padding(top = 20.dp)
        )
        Button(
            onClick = {
                navController.navigate(Routes.InstallationPreflight)
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp)
        ) {
            Text("بررسی آمادگی نصب")
        }
    }
}
