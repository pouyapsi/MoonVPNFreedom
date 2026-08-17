package com.moonvpn.freedom.feature.setup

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
import com.moonvpn.freedom.data.license.LicenseRepository
import com.moonvpn.freedom.navigation.Routes
import com.moonvpn.freedom.ui.components.WizardBackButton

@Composable
fun SetupModeScreen(navController: NavController) {
    val plus = LicenseRepository.isPlus()

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        WizardBackButton(navController::popBackStack)
        Text(
            text = if (plus) "Setup type" else "Free setup",
            style = MaterialTheme.typography.headlineSmall
        )

        if (!plus) {
            Card(modifier = Modifier.fillMaxWidth().padding(top = 20.dp)) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Text("Fixed Free-plan setup")
                    Text(
                        "Marzban, one inbound, one host, no IP limit and up to seven days.",
                        modifier = Modifier.padding(top = 8.dp)
                    )
                    Button(
                        onClick = {
                            SetupFlowRepository.startFreeInstall()
                            navController.navigate(Routes.SetupReview)
                        },
                        modifier = Modifier.fillMaxWidth().padding(top = 16.dp)
                    ) { Text("Confirm and continue") }
                }
            }
            return@Column
        }

        Text(
            "Do you want a fresh panel installation or a controlled migration?",
            modifier = Modifier.padding(top = 8.dp, bottom = 24.dp)
        )
        Button(
            onClick = {
                SetupFlowRepository.startFreshInstall()
                navController.navigate(Routes.PanelSelection)
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Install a new panel") }
        OutlinedButton(
            onClick = {
                SetupFlowRepository.startMigration()
                navController.navigate(Routes.MigrationSelection)
            },
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
        ) { Text("Migrate an existing panel") }
    }
}

