package com.moonvpn.freedom.feature.plus

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.moonvpn.freedom.data.auth.LocalAuthRepository
import com.moonvpn.freedom.data.license.LicenseRepository
import com.moonvpn.freedom.localization.LanguageSelector
import com.moonvpn.freedom.localization.localText
import com.moonvpn.freedom.navigation.Routes
import com.moonvpn.freedom.ui.components.WizardBackButton

@Composable
fun PlusDashboardScreen(navController: NavController) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        LanguageSelector()
        WizardBackButton(navController::popBackStack)
        Text(
            localText("داشبورد Plus", "Plus dashboard", "Панель Plus", "Plus 控制面板"),
            style = MaterialTheme.typography.headlineMedium
        )
        if (!LicenseRepository.isPlus()) {
            Text(localText(
                "برای استفاده از این بخش ابتدا Plus را فعال کنید.",
                "Activate Plus before using this section.",
                "Активируйте Plus, чтобы использовать этот раздел.",
                "请先激活 Plus 才能使用此部分。"
            ))
            Button(
                onClick = { navController.navigate(Routes.PlusBenefits) },
                modifier = Modifier.fillMaxWidth()
            ) { Text(localText("مشاهده امکانات Plus", "View Plus features", "Возможности Plus", "查看 Plus 功能")) }
            return@Column
        }

        Text(localText(
            "مدیریت سرورها، نصب پنل، Relay و ابزارهای تخصصی از این بخش انجام می‌شود.",
            "Manage servers, panel installation, Relay and advanced tools here.",
            "Здесь находятся управление серверами, установка панелей, Relay и расширенные инструменты.",
            "在此管理服务器、安装面板、设置中继和使用高级工具。"
        ))

        Button(
            onClick = { navController.navigate(Routes.ServerAvailability) },
            modifier = Modifier.fillMaxWidth()
        ) { Text(localText("افزودن سرور و نصب پنل", "Add server and install panel", "Добавить сервер и установить панель", "添加服务器并安装面板")) }

        OutlinedButton(
            onClick = { navController.navigate(Routes.SavedServers) },
            modifier = Modifier.fillMaxWidth()
        ) { Text(localText("فهرست سرورها", "Saved servers", "Сохранённые серверы", "已保存的服务器")) }

        OutlinedButton(
            onClick = { navController.navigate(Routes.SavedServers) },
            modifier = Modifier.fillMaxWidth()
        ) { Text(localText("بررسی و بهینه‌سازی کانفیگ‌ها", "Check and optimize configurations", "Проверить и оптимизировать конфигурации", "检查并优化配置")) }

        OutlinedButton(
            onClick = { navController.navigate(Routes.SavedServers) },
            modifier = Modifier.fillMaxWidth()
        ) { Text(localText("تنظیم Relay", "Configure Relay", "Настроить Relay", "配置中继")) }

        OutlinedButton(
            onClick = {
                LocalAuthRepository.signOut()
                navController.navigate(Routes.Login) {
                    popUpTo(0) { inclusive = true }
                    launchSingleTop = true
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text(localText("خروج از حساب", "Sign out")) }

        OutlinedButton(
            onClick = { navController.navigate(Routes.ServerCleanup) },
            modifier = Modifier.fillMaxWidth()
        ) { Text(localText("پاک‌سازی برنامه‌های سرور", "Clean server applications", "Очистить приложения сервера", "清理服务器应用")) }
    }
}
