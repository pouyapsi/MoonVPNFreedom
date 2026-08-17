package com.moonvpn.freedom.feature.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.moonvpn.freedom.data.license.LicenseRepository
import com.moonvpn.freedom.navigation.Routes
import com.moonvpn.freedom.ui.components.WizardBackButton

@Composable
fun SetupReviewScreen(navController: NavController) {
    val state = SetupFlowRepository.current()
    val plus = LicenseRepository.isPlus()

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        WizardBackButton(navController::popBackStack)
        Text("Review selections", style = MaterialTheme.typography.headlineSmall)
        Card(modifier = Modifier.fillMaxWidth().padding(top = 20.dp)) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Plan: ${if (plus) "Plus" else "Free"}")
                Text(
                    "Operation: " + if (state.mode == SetupMode.MIGRATION) {
                        "Migration"
                    } else {
                        "Fresh installation"
                    }
                )
                state.sourcePanel?.let { Text("Source panel: ${it.displayName()}") }
                state.targetPanel?.let { Text("Target panel: ${it.displayName()}") }
                if (state.inbounds.isNotEmpty()) {
                    Text(
                        "Inbounds: " + state.inbounds.joinToString {
                            "${it.protocol.title}:${it.port}"
                        }
                    )
                    Text(
                        if (state.automaticInbounds) {
                            "Selection: automatic recommendation for unstable networks"
                        } else {
                            "Selection: manual"
                        }
                    )
                }
                if (!plus) {
                    Text("Limit: seven days, no IP limit, one inbound and one host")
                }
            }
        }
        Text(
            "Next, the app performs safe preflight checks, backup and rollback preparation.",
            modifier = Modifier.padding(top = 20.dp)
        )
        Button(
            onClick = { navController.navigate(Routes.InstallationPreflight) },
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp)
        ) { Text("Check installation readiness") }
    }
}

