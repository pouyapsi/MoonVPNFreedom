package com.moonvpn.freedom.feature.language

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.moonvpn.freedom.localization.LanguageManager
import com.moonvpn.freedom.navigation.Routes

@Composable
fun LanguageScreen(navController: NavController) {
    val context = LocalContext.current

    fun select(language: String) {
        LanguageManager.select(context, language)
        navController.navigate(Routes.Welcome) {
            popUpTo(Routes.Language) { inclusive = true }
            launchSingleTop = true
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("Language  •  زبان", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Select your preferred language",
            modifier = Modifier.padding(top = 8.dp, bottom = 32.dp)
        )
        Button(
            onClick = { select("en") },
            modifier = Modifier.fillMaxWidth()
        ) { Text("English") }
        OutlinedButton(
            onClick = { select("fa") },
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
        ) { Text("فارسی") }
        OutlinedButton(
            onClick = { select("ru") },
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
        ) { Text("Русский") }
        OutlinedButton(
            onClick = { select("zh") },
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
        ) { Text("简体中文") }
    }
}
