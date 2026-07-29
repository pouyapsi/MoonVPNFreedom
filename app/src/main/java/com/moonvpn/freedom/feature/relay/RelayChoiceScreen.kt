package com.moonvpn.freedom.feature.relay

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.moonvpn.freedom.navigation.Routes

@Composable
fun RelayChoiceScreen(
    navController: NavController
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {

        Text(
            text = "Do you use a relay server?"
        )

        Text(
            text = "آیا از ریلی استفاده می‌کنید؟",
            modifier = Modifier.padding(
                top = 8.dp,
                bottom = 24.dp
            )
        )

        Button(
            onClick = {
                navController.navigate(Routes.Relay)
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Yes, I use a relay")
        }

        OutlinedButton(
            onClick = {
                navController.navigate(Routes.ConnectionCheck)
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp)
        ) {
            Text("No, continue without relay")
        }
    }
}