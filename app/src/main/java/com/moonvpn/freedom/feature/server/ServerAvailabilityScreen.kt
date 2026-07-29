package com.moonvpn.freedom.feature.server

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
import com.moonvpn.freedom.navigation.Routes

@Composable
fun ServerAvailabilityScreen(
    navController: NavController
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {

        Text(
            text = "Do you already have a server?",
            style = MaterialTheme.typography.headlineSmall
        )

        Text(
            text = "آیا از قبل سرور دارید؟",
            modifier = Modifier.padding(
                top = 8.dp,
                bottom = 24.dp
            )
        )

        Card(
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(20.dp)
            ) {

                Text(
                    text = "I have a server",
                    style = MaterialTheme.typography.titleMedium
                )

                Text(
                    text = "Use your own VPS server.",
                    modifier = Modifier.padding(top = 6.dp)
                )

                Button(
                    onClick = {
                        navController.navigate(Routes.ServerSetup)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp)
                ) {
                    Text("Yes, I have a server")
                }
            }
        }

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp)
        ) {
            Column(
                modifier = Modifier.padding(20.dp)
            ) {

                Text(
                    text = "I need a server",
                    style = MaterialTheme.typography.titleMedium
                )

                Text(
                    text = "Server purchase will be available here.",
                    modifier = Modifier.padding(top = 6.dp)
                )

                OutlinedButton(
                    onClick = {
                        // Marketplace will be connected later.
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp)
                ) {
                    Text("I need a server")
                }
            }
        }
    }
}