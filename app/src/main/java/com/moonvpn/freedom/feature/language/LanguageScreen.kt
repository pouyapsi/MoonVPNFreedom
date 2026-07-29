package com.moonvpn.freedom.feature.language

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.moonvpn.freedom.navigation.Routes

@Composable
fun LanguageScreen(
    navController: NavController
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "Choose Language",
            style = MaterialTheme.typography.headlineMedium
        )

        Text(
            text = "زبان را انتخاب کنید",
            modifier = Modifier.padding(top = 8.dp, bottom = 40.dp)
        )

        Button(
            onClick = {
                navController.navigate(Routes.Welcome)
            }
        ) {
            Text("English")
        }

        OutlinedButton(
            onClick = {
                navController.navigate(Routes.Welcome)
            },
            modifier = Modifier.padding(top = 12.dp)
        ) {
            Text("فارسی")
        }
    }
}