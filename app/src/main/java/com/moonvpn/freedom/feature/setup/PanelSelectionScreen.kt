package com.moonvpn.freedom.feature.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.moonvpn.freedom.installer.PanelType
import com.moonvpn.freedom.data.license.LicenseRepository
import com.moonvpn.freedom.localization.localText
import com.moonvpn.freedom.navigation.Routes
import com.moonvpn.freedom.ui.components.WizardBackButton

@Composable
fun PanelSelectionScreen(navController: NavController) {
    val plus = LicenseRepository.isPlus()
    var lockedPanel by remember { mutableStateOf<PanelCatalogEntry?>(null) }
    lockedPanel?.let { entry ->
        AlertDialog(
            onDismissRequest = { lockedPanel = null },
            title = { Text(localText("نیاز به Plus", "Plus required", "Требуется Plus", "需要 Plus")) },
            text = { Text(localText(
                "نصب ${entry.title} فقط پس از خرید Plus فعال می‌شود. نصب رایگان مرزبان همچنان در دسترس است.",
                "Installing ${entry.title} requires Plus. Free Marzban installation remains available.",
                "Для установки ${entry.title} требуется Plus.",
                "安装 ${entry.title} 需要 Plus。"
            )) },
            confirmButton = {
                TextButton(onClick = {
                    lockedPanel = null
                    navController.navigate(Routes.PlusBenefits)
                }) { Text(localText("خرید Plus", "Get Plus", "Купить Plus", "购买 Plus")) }
            },
            dismissButton = {
                TextButton(onClick = { lockedPanel = null }) {
                    Text(localText("بعداً", "Not now", "Позже", "暂不"))
                }
            }
        )
    }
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
            "چهار پنل فعال است: مرزبان، پاسارگارد، 3x-ui و نسخه آزمایشی Hiddify Manager.",
            "Four panels are enabled: Marzban, PasarGuard, 3x-ui, and the Hiddify Manager testing release.",
            "Доступны четыре панели: Marzban, PasarGuard, 3x-ui и тестовая версия Hiddify Manager.",
            "现已启用四个面板：Marzban、PasarGuard、3x-ui 和 Hiddify Manager 测试版。"
        ))
        Text(localText(
            "رتبه‌بندی پیشنهادی: 3x-ui ★★★★★، پاسارگارد ★★★★، مرزبان ★★★.",
            "Suggested ranking: 3x-ui ★★★★★, PasarGuard ★★★★, Marzban ★★★.",
            "Рейтинг: 3x-ui ★★★★★, PasarGuard ★★★★, Marzban ★★★.",
            "建议排序：3x-ui ★★★★★，PasarGuard ★★★★，Marzban ★★★。"
        ))
        PanelCatalog.activeEntries.forEach { entry ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Text("${entry.rank}. ${entry.title} ${"★".repeat(entry.stars)}" +
                        if (entry.recommended) " — ${localText("پیشنهادی", "Recommended", "Рекомендуется", "推荐")}" else "",
                        style = MaterialTheme.typography.titleLarge)
                    Text(
                        panelRecommendation(entry.panel),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text("Capabilities: ${entry.capabilities.joinToString()}")
                    Text("Requirements: ${entry.requirements.joinToString()}")
                    Text("Limitations: ${entry.limitations.joinToString()}",
                        color = MaterialTheme.colorScheme.error)
                    OutlinedButton(
                        onClick = {
                            when {
                                plus -> {
                                    SetupFlowRepository.selectTarget(entry.panel)
                                    navController.navigate(Routes.InboundSelection)
                                }
                                entry.panel == PanelType.MARZBAN -> {
                                    LicenseRepository.setFree()
                                    SetupFlowRepository.startFreeInstall()
                                    navController.navigate(Routes.SetupReview)
                                }
                                else -> lockedPanel = entry
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(localText(
                            if (!plus && entry.panel == PanelType.MARZBAN) "نصب رایگان ${entry.title}"
                            else if (!plus) "🔒 ${entry.title} (Plus)" else "انتخاب ${entry.title}",
                            if (!plus && entry.panel == PanelType.MARZBAN) "Install ${entry.title} free"
                            else if (!plus) "🔒 ${entry.title} (Plus)" else "Select ${entry.title}",
                            "Выбрать ${entry.title}", "选择 ${entry.title}"
                        ))
                    }
                }
            }
        }
    }
}

internal fun PanelType.displayName(): String = PanelCatalog.entry(this).title

@Composable
private fun panelRecommendation(panel: PanelType): String = when (panel) {
    PanelType.THREE_X_UI -> localText(
        "انتخاب پیشنهادی برای کاربران Plus",
        "Recommended first for Plus users",
        "Первый рекомендуемый вариант для Plus",
        "Plus 用户首选"
    )
    PanelType.PASARGUARD -> localText(
        "انتخاب دوم پس از 3x-ui",
        "Second choice after 3x-ui",
        "Второй вариант после 3x-ui",
        "3x-ui 之后的第二选择"
    )
    PanelType.MARZBAN -> localText(
        "گزینه ساده‌تر و مناسب مسیر رایگان",
        "Simpler option and the free-path panel",
        "Более простой вариант для бесплатного режима",
        "更简单，适合免费路径"
    )
    PanelType.HIDDIFY -> localText(
        "نسخه آزمایشی؛ فقط روی سرور تمیز Ubuntu 22.04",
        "Testing release; use only a clean Ubuntu 22.04 server",
        "Тестовая версия; только чистый сервер Ubuntu 22.04",
        "测试版本；仅使用全新 Ubuntu 22.04 服务器"
    )
    else -> ""
}
