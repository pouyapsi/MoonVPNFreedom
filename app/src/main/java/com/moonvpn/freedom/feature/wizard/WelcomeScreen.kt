package com.moonvpn.freedom.feature.wizard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.moonvpn.freedom.navigation.Routes
import com.moonvpn.freedom.localization.localText
import com.moonvpn.freedom.ui.components.LanguageSelector

@Composable
fun WelcomeScreen(
    navController: NavController
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp)
    ) {
        LanguageSelector(Modifier.align(Alignment.TopEnd))
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "MoonGate",
                style = MaterialTheme.typography.headlineLarge
            )

            Text(
                text = localText(
                    fa = "اینترنت آزاد برای همه",
                    en = "Freedom for everyone",
                    ru = "Свободный интернет для всех",
                    zh = "人人享有自由互联网"
                ),
                modifier = Modifier.padding(
                    top = 12.dp,
                    bottom = 40.dp
                )
            )

            Button(
                onClick = {
                    navController.navigate(Routes.PlusDashboard)
                }
            ) {
                Text(
                    localText(
                        fa = "شروع",
                        en = "Start",
                        ru = "Начать",
                        zh = "开始"
                    )
                )
            }
        }
    }
}
