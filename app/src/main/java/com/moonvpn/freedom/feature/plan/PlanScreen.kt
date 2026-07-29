package com.moonvpn.freedom.feature.plan
import com.moonvpn.freedom.navigation.Routes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController

@Composable
fun PlanScreen(
    navController: NavController
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "Choose Your Plan",
            style = MaterialTheme.typography.headlineMedium
        )

        Text(
            text = "انتخاب نوع استفاده",
            modifier = Modifier.padding(top = 8.dp, bottom = 24.dp)
        )

        Card(
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(20.dp)
            ) {
                Text(
                    text = "Free",
                    style = MaterialTheme.typography.titleLarge
                )

                Text(
                    text = "One tested and optimized VPN connection.",
                    modifier = Modifier.padding(top = 8.dp)
                )

                Button(
    onClick = {
        navController.navigate(Routes.ServerAvailability)
    },
                    modifier = Modifier.padding(top = 16.dp)
                ) {
                    Text("Continue with Free")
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
                    text = "Plus",
                    style = MaterialTheme.typography.titleLarge
                )

                Text(
                    text = "Full server management and advanced features.",
                    modifier = Modifier.padding(top = 8.dp)
                )

                OutlinedButton(
                    onClick = {
                        // TON payment will be connected later.
                    },
                    modifier = Modifier.padding(top = 16.dp)
                ) {
                    Text("Plus — 4 TON")
                }
            }
        }
    }
}