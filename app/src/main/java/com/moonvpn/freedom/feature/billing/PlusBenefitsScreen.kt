package com.moonvpn.freedom.feature.billing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.moonvpn.freedom.security.DeveloperPlusAccess
import com.moonvpn.freedom.ui.components.WizardBackButton
import com.moonvpn.freedom.localization.localText

@Composable
fun PlusBenefitsScreen(
    onContinueToPayment: () -> Unit,
    onDeveloperActivated: () -> Unit,
    onBack: () -> Unit
) {
    val benefits = listOf(
        localText(
            "انتخاب و نصب واقعی هفت پنل پشتیبانی‌شده",
            "Choose and install any of the seven supported panels",
            "Выбор и установка любой из семи поддерживаемых панелей",
            "选择并安装七种受支持面板中的任意一种"
        ),
        localText(
            "نصب پنل تازه یا مهاجرت کنترل‌شده همراه با پشتیبان‌گیری و امکان بازگشت",
            "Fresh installation or controlled migration with backup and rollback",
            "Новая установка или контролируемая миграция с резервной копией и откатом",
            "全新安装或受控迁移，并支持备份和回滚"
        ),
        localText(
            "دسترسی مدیریتی به پنل و امکان تعیین نام کاربری و رمز ورود",
            "Panel administrator access with your chosen username and password",
            "Доступ администратора панели с выбранными логином и паролем",
            "面板管理员权限，可自定义用户名和密码"
        ),
        localText(
            "استفاده از سرور Relay و انتخاب بهترین مسیر براساس پینگ، نوسان و پایداری",
            "Relay support and route selection based on latency, jitter and stability",
            "Поддержка Relay и выбор маршрута по задержке, джиттеру и стабильности",
            "支持中继服务器，并根据延迟、抖动和稳定性选择路径"
        ),
        localText(
            "انتخاب Inboundها و روش‌های اتصال پشتیبانی‌شده توسط پنل",
            "Choose inbounds and connection methods supported by the selected panel",
            "Выбор входящих подключений и методов, поддерживаемых выбранной панелью",
            "选择面板支持的入站和连接方式"
        ),
        localText(
            "ساخت SSL، Host، پورت‌ها و تنظیمات Firewall موردنیاز",
            "Configure SSL, hosts, ports and required firewall rules",
            "Настройка SSL, хостов, портов и необходимых правил брандмауэра",
            "配置 SSL、主机、端口和所需防火墙规则"
        ),
        localText(
            "بهینه‌سازی اندازه‌گیری‌شده شبکه همراه با آزمایش قبل و بعد از تغییر",
            "Measured network optimization with before-and-after testing",
            "Измеряемая оптимизация сети с тестированием до и после изменений",
            "通过变更前后测试进行可量化的网络优化"
        ),
        localText(
            "ساخت اشتراک آزمایشی، بررسی اتصال و رفع خطا پیش از تحویل",
            "Create a test subscription, verify connectivity and diagnose failures before delivery",
            "Создание тестовой подписки, проверка подключения и диагностика до выдачи",
            "创建测试订阅，并在交付前验证连接和诊断故障"
        )
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        WizardBackButton(onBack)
        Text(
            text = "MoonVPN Freedom Plus",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold
        )
        Text(
            localText(
                "پیش از پرداخت، امکاناتی را که با فعال‌سازی Plus دریافت می‌کنید بررسی کنید.",
                "Review what Plus includes before making a payment.",
                "Перед оплатой ознакомьтесь с возможностями Plus.",
                "付款前请查看 Plus 包含的功能。"
            )
        )

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                benefits.forEach { benefit ->
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "✓",
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(end = 10.dp)
                        )
                        Text(text = benefit)
                    }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = localText(
                        "هزینه فعال‌سازی",
                        "Activation price",
                        "Стоимость активации",
                        "激活价格"
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "4 TON",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 8.dp)
                )
                Text(
                    text = localText(
                        "پرداخت باید توسط سرور MoonVPN تأیید شود. ارسال TXID به‌تنهایی باعث فعال‌شدن Plus نمی‌شود.",
                        "Payment must be verified by the MoonVPN server. Submitting a TXID alone does not activate Plus.",
                        "Платёж должен быть подтверждён сервером MoonVPN. Одной отправки TXID недостаточно.",
                        "付款必须由 MoonVPN 服务器验证；仅提交 TXID 不会激活 Plus。"
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        }

        Text(
            text = localText(
                "کیفیت نهایی به وضعیت اینترنت، موقعیت سرورها و قابلیت‌های پنل انتخابی وابسته است و عدد ثابتی برای سرعت یا پینگ تضمین نمی‌شود.",
                "Final quality depends on your network, server locations and panel capabilities; fixed speed or latency cannot be guaranteed.",
                "Итоговое качество зависит от сети, расположения серверов и возможностей панели; фиксированные скорость и задержка не гарантируются.",
                "最终质量取决于网络、服务器位置和面板能力，无法保证固定速度或延迟。"
            ),
            style = MaterialTheme.typography.bodySmall
        )

        Button(
            onClick = onContinueToPayment,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                localText(
                    "ادامه و پرداخت 4 TON",
                    "Continue and pay 4 TON",
                    "Продолжить и оплатить 4 TON",
                    "继续并支付 4 TON"
                )
            )
        }

        if (DeveloperPlusAccess.isAvailable) {
            OutlinedButton(
                onClick = {
                    DeveloperPlusAccess.grant()
                    onDeveloperActivated()
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    localText(
                        "ورود مالک به Plus (فقط نسخه Debug)",
                        "Owner Plus access (Debug build only)",
                        "Доступ владельца к Plus (только Debug)",
                        "所有者 Plus 权限（仅限调试版）"
                    )
                )
            }
        }

    }
}
