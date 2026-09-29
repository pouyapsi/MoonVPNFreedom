package com.moonvpn.freedom.feature.plus

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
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
import com.moonvpn.freedom.data.auth.AuthSessionRepository
import com.moonvpn.freedom.data.license.LicenseRepository
import com.moonvpn.freedom.localization.localText
import com.moonvpn.freedom.navigation.Routes
import com.moonvpn.freedom.ui.components.WizardBackButton
import com.moonvpn.freedom.ui.components.LanguageSelector
import com.moonvpn.freedom.feature.mirza.MirzaSetupButton

@Composable
fun PlusDashboardScreen(navController: NavController) {
    var accountSession by remember { mutableStateOf(AuthSessionRepository.current()) }
    val plus = LicenseRepository.isPlus()
    val openPlusFeature: (String) -> Unit = { route ->
        navController.navigate(if (plus) route else Routes.PlusBenefits)
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .safeDrawingPadding()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OutlinedButton(
            onClick = {
                if (accountSession == null) {
                    navController.navigate(Routes.AccountLogin)
                } else {
                    AuthSessionRepository.clear()
                    accountSession = null
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                if (accountSession == null) {
                    localText(
                        "ورود به حساب MoonGate",
                        "Sign in to MoonGate",
                        "Войти в MoonGate",
                        "登录 MoonGate"
                    )
                } else {
                    localText(
                        "خروج از حساب کاربری",
                        "Sign out",
                        "Выйти из аккаунта",
                        "退出账户"
                    )
                }
            )
        }

        LanguageSelector()
        WizardBackButton(navController::popBackStack)
        Text(
            localText("MoonGate", "MoonGate", "MoonGate", "MoonGate"),
            style = MaterialTheme.typography.headlineMedium
        )
        Text(localText(
            if (plus) "نصب پنل و همه ابزارهای مدیریتی فعال است." else "نصب رایگان مرزبان فعال است؛ قابلیت‌های قفل‌شده پس از خرید Plus باز می‌شوند.",
            if (plus) "Panel installation and all management tools are active." else "Free Marzban installation is active; locked tools require Plus.",
            if (plus) "Установка панелей и все инструменты управления активны." else "Бесплатная установка Marzban активна; закрытые функции требуют Plus.",
            if (plus) "面板安装和所有管理工具均已启用。" else "免费 Marzban 安装可用；锁定功能需要 Plus。"
        ))

        SmartVpnLauncherCard(
            plus = plus,
            onOpen = { openPlusFeature(Routes.SmartVpn) }
        )

        Button(
            onClick = { navController.navigate(Routes.ServerAvailability) },
            modifier = Modifier.fillMaxWidth()
        ) { Text(localText("افزودن سرور و نصب پنل", "Add server and install panel", "Добавить сервер и установить панель", "添加服务器并安装面板")) }

        OutlinedButton(
            onClick = { navController.navigate(Routes.InfrastructureStore) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(localText(
                "خرید دامنه یا سرور",
                "Buy a domain or server",
                "Купить домен или сервер",
                "购买域名或服务器"
            ))
        }

        OutlinedButton(
            onClick = { openPlusFeature(Routes.SavedServers) },
            modifier = Modifier.fillMaxWidth()
        ) { Text(localText(if (plus) "فهرست سرورها" else "🔒 فهرست سرورها (Plus)", if (plus) "Saved servers" else "🔒 Saved servers (Plus)", "Сохранённые серверы", "已保存的服务器")) }

        OutlinedButton(
            onClick = { openPlusFeature(Routes.ConfigurationCheck) },
            modifier = Modifier.fillMaxWidth()
        ) { Text(localText(if (plus) "بررسی و بهینه‌سازی کانفیگ‌ها" else "🔒 بررسی و بهینه‌سازی (Plus)", if (plus) "Check and optimize configurations" else "🔒 Check and optimize (Plus)", "Проверить и оптимизировать конфигурации", "检查并优化配置")) }

        OutlinedButton(
            onClick = { openPlusFeature(Routes.SavedServers) },
            modifier = Modifier.fillMaxWidth()
        ) { Text(localText(if (plus) "تنظیم Relay" else "🔒 تنظیم Relay (Plus)", if (plus) "Configure Relay" else "🔒 Configure Relay (Plus)", "Настроить Relay", "配置中继")) }

        OutlinedButton(
            onClick = { openPlusFeature(Routes.ServerCleanup) },
            modifier = Modifier.fillMaxWidth()
        ) { Text(localText(if (plus) "پاک‌سازی برنامه‌های سرور" else "🔒 پاک‌سازی سرور (Plus)", if (plus) "Clean server applications" else "🔒 Clean server applications (Plus)", "Очистить приложения сервера", "清理服务器应用")) }

        MirzaSetupButton(navController)

        PrivacyPolicyButton()
        AccountDeletionButton { navController.navigate(Routes.AccountDeletion) }

        OutlinedButton(onClick = { navController.navigate(Routes.SupportChat) },
            modifier = Modifier.fillMaxWidth()) {
            Text(localText("گفت‌وگو با پشتیبانی", "Support conversation"))
        }

        if (!plus) {
            Button(
                onClick = { navController.navigate(Routes.PlusBenefits) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(localText("خرید Plus و بازکردن همه امکانات", "Get Plus and unlock everything", "Купить Plus", "购买 Plus"))
            }
        }
    }
}
