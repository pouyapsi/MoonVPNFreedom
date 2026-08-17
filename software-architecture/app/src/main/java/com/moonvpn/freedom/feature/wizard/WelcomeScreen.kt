package com.moonvpn.freedom.feature.wizard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import com.moonvpn.freedom.localization.LanguageSelector
import com.moonvpn.freedom.localization.localText
import com.moonvpn.freedom.navigation.Routes

@Composable
fun WelcomeScreen(navController: NavController) {
    Column(
        modifier = Modifier.fillMaxSize().padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        LanguageSelector(modifier = Modifier.padding(bottom = 20.dp))
        Text(text = "Moon VPN Freedom", style = MaterialTheme.typography.headlineLarge)
        Text(
            text = localText("اینترنت آزاد برای همه", "Freedom for everyone"),
            modifier = Modifier.padding(top = 12.dp, bottom = 40.dp)
        )
        Button(onClick = { navController.navigate(Routes.Plan) }) {
            Text(localText("شروع", "Start"))
        }
    }
}
