package com.moonvpn.freedom.feature.delivery

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.moonvpn.freedom.data.repository.ServerRepository
import com.moonvpn.freedom.delivery.DeliveryRepository
import com.moonvpn.freedom.localization.localText
import com.moonvpn.freedom.ui.components.WizardBackButton

@Composable
fun DeliveryReportScreen(
    onBack: () -> Unit,
    onFinished: () -> Unit
) {
    val report = DeliveryRepository.current()
    var revealPassword by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        WizardBackButton(onBack)
        Text(
            localText(
                "گزارش تحویل نهایی",
                "Final delivery report",
                "Итоговый отчёт",
                "最终交付报告"
            ),
            style = MaterialTheme.typography.headlineSmall
        )

        if (report == null || !report.ready) {
            Text(
                localText(
                    "تحویل تا موفقیت همهٔ آزمون‌ها مسدود است. نصب پنل به‌تنهایی به معنی آماده‌بودن سرویس نیست.",
                    "Delivery is blocked until every test passes. Installing the panel alone does not make the service ready.",
                    "Выдача заблокирована до успешного прохождения всех тестов.",
                    "所有测试通过之前，交付将被阻止。"
                ),
                color = MaterialTheme.colorScheme.error
            )
            return@Column
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Text("Panel: ${report.panel}")
                Text("URL: ${report.panelUrl}")
                Text("Username: ${report.panelUsername}")
                Text("Password: ${if (revealPassword) report.panelPassword else "••••••••••••"}")
                Text("Path: ${report.selectedPath}")
                report.inbounds.forEach { Text("${it.protocol.title}: ${it.port}") }
                report.healthChecks.forEach {
                    Text("${if (it.success) "✓" else "✗"} ${it.name}: ${it.detail}")
                }
            }
        }

        Button(
            onClick = { revealPassword = !revealPassword },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                if (revealPassword) {
                    localText("مخفی‌کردن رمز", "Hide password", "Скрыть пароль", "隐藏密码")
                } else {
                    localText("نمایش رمز", "Reveal password", "Показать пароль", "显示密码")
                }
            )
        }
        Button(
            onClick = {
                revealPassword = false
                ServerRepository.clearSecrets()
                DeliveryRepository.clear()
                onFinished()
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                localText(
                    "پایان و پاک‌کردن اطلاعات محرمانه",
                    "Finish and clear setup secrets",
                    "Завершить и удалить секреты",
                    "完成并清除敏感信息"
                )
            )
        }
        Text(
            localText(
                "برای آزادی اینترنت، برای همهٔ انسان‌ها",
                "Internet freedom for every human being",
                "Свобода интернета для каждого человека",
                "为了每个人的互联网自由"
            )
        )
    }
}
