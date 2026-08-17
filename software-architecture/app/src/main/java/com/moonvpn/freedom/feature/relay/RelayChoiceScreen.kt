package com.moonvpn.freedom.feature.relay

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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.moonvpn.freedom.data.license.LicenseRepository
import com.moonvpn.freedom.data.repository.ServerRepository
import com.moonvpn.freedom.navigation.Routes

@Composable
fun RelayChoiceScreen(navController: NavController) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        if (!LicenseRepository.isPlus()) {
            Text("Relay requires Plus", style = MaterialTheme.typography.headlineSmall)
            Text(
                "The Free plan checks a direct connection.",
                modifier = Modifier.padding(top = 8.dp, bottom = 24.dp)
            )
            Button(
                onClick = {
                    ServerRepository.disableRelay()
                    navController.navigate(Routes.ConnectionCheck)
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Continue with direct connection") }
            return@Column
        }

        Text("Do you want to use a Relay server?", style = MaterialTheme.typography.headlineSmall)
        Text(
            "The app tests the direct and Relay paths and uses the most stable route.",
            modifier = Modifier.padding(top = 8.dp, bottom = 24.dp)
        )

        Button(
            onClick = { navController.navigate(Routes.Relay) },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Yes, configure Relay") }

        OutlinedButton(
            onClick = {
                ServerRepository.disableRelay()
                navController.navigate(Routes.ConnectionCheck)
            },
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
        ) { Text("No, use a direct connection") }
    }
}

