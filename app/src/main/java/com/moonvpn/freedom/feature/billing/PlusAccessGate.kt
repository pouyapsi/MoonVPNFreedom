package com.moonvpn.freedom.feature.billing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.moonvpn.freedom.data.license.LicenseRepository
import com.moonvpn.freedom.localization.localText
import com.moonvpn.freedom.navigation.Routes
import com.moonvpn.freedom.ui.components.WizardBackButton

@Composable
fun PlusAccessGate(
    navController: NavController,
    featureName: String,
    content: @Composable () -> Unit
) {
    if (LicenseRepository.isPlus()) {
        content()
        return
    }
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        WizardBackButton(navController::popBackStack)
        Text(
            localText("قابلیت Plus", "Plus feature", "Функция Plus", "Plus 功能"),
            style = MaterialTheme.typography.headlineSmall
        )
        Text(
            localText(
                "$featureName فقط پس از خرید Plus در دسترس است.",
                "$featureName is available after activating Plus.",
                "$featureName доступно после активации Plus.",
                "$featureName 仅在激活 Plus 后可用。"
            ),
            modifier = Modifier.padding(top = 8.dp, bottom = 20.dp)
        )
        Button(
            onClick = { navController.navigate(Routes.PlusBenefits) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(localText("خرید Plus", "Get Plus", "Купить Plus", "购买 Plus"))
        }
    }
}
