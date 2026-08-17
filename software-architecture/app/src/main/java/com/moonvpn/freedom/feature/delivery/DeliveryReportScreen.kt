package com.moonvpn.freedom.feature.delivery

import android.widget.Toast
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.moonvpn.freedom.data.repository.ServerRepository
import com.moonvpn.freedom.data.license.LicenseRepository
import com.moonvpn.freedom.delivery.DeliveryRepository
import com.moonvpn.freedom.localization.localText
import com.moonvpn.freedom.ui.components.WizardBackButton

@Composable
fun DeliveryReportScreen(
    onBack: () -> Unit,
    onFinished: () -> Unit
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val report = DeliveryRepository.current()
    val relayRequested = ServerRepository.getServer()?.hasRelay == true
    val isPlus = LicenseRepository.isPlus()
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
                Text(
                    text = "URL: ${report.panelUrl}",
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable(enabled = report.panelUrl.isNotBlank()) {
                        uriHandler.openUri(report.panelUrl)
                    }
                )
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
        if (relayRequested) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = localText(
                        "نصب پنل تمام شده است، اما تنظیم Relay باید جداگانه تکمیل شود. پس از ذخیره، برنامه مستقیم فهرست سرورها را باز می‌کند؛ این سرور را انتخاب کنید و «تنظیم ریلی برای این سرور» را بزنید.",
                        "Panel installation is complete, but Relay setup must be finished separately. After saving, the app opens the server list; select this server and choose Configure Relay.",
                        "Установка панели завершена, но настройку Relay нужно закончить отдельно. После сохранения откроется список серверов; выберите этот сервер и настройте Relay.",
                        "面板安装已完成，但中继设置需要单独完成。保存后应用会打开服务器列表；请选择此服务器并配置中继。"
                    ),
                    modifier = Modifier.padding(16.dp),
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
        Button(
            onClick = {
                revealPassword = false
                ServerRepository.saveCurrentToList(
                    panelName = report.panel.name,
                    panelUrl = report.panelUrl,
                    installedInbounds = report.inbounds.map {
                        "${it.protocol.name}:${it.port}"
                    }
                )
                if (relayRequested) {
                    Toast.makeText(
                        context,
                        localText(
                            "برای تکمیل کار، همین سرور را از فهرست انتخاب کنید و «تنظیم ریلی» را بزنید.",
                            "To finish, select this server from the list and tap Configure Relay.",
                            "Для завершения выберите этот сервер и нажмите «Настроить Relay».",
                            "要完成设置，请从列表中选择此服务器并点击“配置中继”。"
                        ),
                        Toast.LENGTH_LONG
                    ).show()
                }
                DeliveryRepository.clear()
                onFinished()
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                localText(
                    if (isPlus) "ذخیره و رفتن به فهرست سرورها" else "ذخیره در فهرست سرورها",
                    if (isPlus) "Save and open server list" else "Save to server list",
                    if (isPlus) "Сохранить и открыть список" else "Сохранить в списке серверов",
                    if (isPlus) "保存并打开服务器列表" else "保存到服务器列表"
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
