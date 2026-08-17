package com.moonvpn.freedom.feature.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.moonvpn.freedom.installer.PanelType
import com.moonvpn.freedom.localization.localText
import com.moonvpn.freedom.navigation.Routes
import com.moonvpn.freedom.ui.components.WizardBackButton

@Composable
fun PanelSelectionScreen(navController: NavController) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        WizardBackButton(navController::popBackStack)
        Text(
            localText("انتخاب پنل تازه", "Choose a new panel", "Выберите новую панель", "选择新面板"),
            style = MaterialTheme.typography.headlineSmall
        )
        Text(localText(
            "در این نسخه ۴ پنل اصلی فعال است: مرزبان، پاسارگارد، 3x-ui و هیدیفای. پنل‌های بیشتر در آپدیت‌های بعدی اضافه می‌شوند.",
            "This version enables 4 primary panels: Marzban, PasarGuard, 3x-ui and Hiddify. More panels will be added in future updates.",
            "Перед установкой проверьте возможности и ограничения.",
            "安装前请查看功能和限制。"
        ))
        PanelCatalog.activeEntries.forEach { entry ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Text(entry.title + if (entry.recommended) " ★" else "",
                        style = MaterialTheme.typography.titleLarge)
                    Text("Capabilities: ${entry.capabilities.joinToString()}")
                    Text("Requirements: ${entry.requirements.joinToString()}")
                    Text("Limitations: ${entry.limitations.joinToString()}",
                        color = MaterialTheme.colorScheme.error)
                    OutlinedButton(
                        onClick = {
                            SetupFlowRepository.selectTarget(entry.panel)
                            navController.navigate(Routes.InboundSelection)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(localText(
                            "انتخاب ${entry.title}", "Select ${entry.title}",
                            "Выбрать ${entry.title}", "选择 ${entry.title}"
                        ))
                    }
                }
            }
        }
    }
}

internal fun PanelType.displayName(): String = PanelCatalog.entry(this).title
