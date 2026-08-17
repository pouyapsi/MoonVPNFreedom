package com.moonvpn.freedom.feature.splash

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.moonvpn.freedom.data.license.LicenseRepository
import com.moonvpn.freedom.localization.LanguageManager
import androidx.navigation.NavController
import com.moonvpn.freedom.navigation.Routes
import kotlinx.coroutines.delay

@Composable
fun SplashScreen(
    navController: NavController
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        delay(1200)

        val destination =
            if (LicenseRepository.isPlus()) {
                Routes.PlusDashboard
            } else if (LanguageManager.selectedLanguage(context) == null) {
                Routes.Language
            } else {
                Routes.Welcome
            }
        navController.navigate(destination) {
            popUpTo(Routes.Splash) {
                inclusive = true
            }
        }
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator()
    }
}
