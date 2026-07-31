package com.moonvpn.freedom.feature.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.moonvpn.freedom.installer.PanelType
import com.moonvpn.freedom.navigation.Routes
import com.moonvpn.freedom.ui.components.WizardBackButton
import com.moonvpn.freedom.migration.MigrationCatalog

@Composable
fun MigrationSelectionScreen(navController: NavController) {
    var source by remember { mutableStateOf<PanelType?>(null) }
    var target by remember { mutableStateOf<PanelType?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        WizardBackButton(navController::popBackStack)
        Text(
            text = "مهاجرت پنل",
            style = MaterialTheme.typography.headlineSmall
        )
        Text("پنل مبدأ")
        PanelType.entries.forEach { panel ->
            OutlinedButton(
                onClick = {
                    source = panel
                    if (target == panel) target = null
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    if (source == panel) {
                        "✓ ${panel.displayName()}"
                    } else {
                        panel.displayName()
                    }
                )
            }
        }

        Text(
            text = "پنل مقصد",
            modifier = Modifier.padding(top = 12.dp)
        )
        PanelType.entries
            .filter { candidate ->
                source != null && MigrationCatalog.route(source!!, candidate) != null
            }
            .forEach { panel ->
                OutlinedButton(
                    onClick = { target = panel },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (target == panel) {
                            "✓ ${panel.displayName()}"
                        } else {
                            panel.displayName()
                        }
                    )
                }
            }

        Button(
            onClick = {
                SetupFlowRepository.selectMigration(
                    source = checkNotNull(source),
                    target = checkNotNull(target)
                )
                navController.navigate(Routes.BackupUpload)
            },
            enabled = source != null && target != null,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp)
        ) {
            Text("ادامه برای بارگذاری پشتیبان")
        }

        if (source != null &&
            PanelType.entries.none { MigrationCatalog.route(source!!, it) != null }
        ) {
            Text(
                "برای این پنل مبدأ مسیر مهاجرت رسمی و قابل‌اعتماد پیدا نشد.",
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}
