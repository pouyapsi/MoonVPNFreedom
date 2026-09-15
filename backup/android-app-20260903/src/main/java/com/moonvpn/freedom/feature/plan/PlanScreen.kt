package com.moonvpn.freedom.feature.plan

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.moonvpn.freedom.data.license.LicenseRepository
import com.moonvpn.freedom.navigation.Routes
import com.moonvpn.freedom.localization.localText

@Composable
fun PlanScreen(navController: NavController) {
    LaunchedEffect(Unit) {
        if (LicenseRepository.isPlus()) {
            navController.navigate(Routes.PlusDashboard) {
                popUpTo(Routes.Plan) { inclusive = true }
                launchSingleTop = true
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = localText(
                fa = "انتخاب پلن",
                en = "Choose a plan",
                ru = "Выберите тариф",
                zh = "选择方案"
            ),
            style = MaterialTheme.typography.headlineMedium
        )
        Text(
            text = localText(
                fa = "امکانات موردنیاز خود را انتخاب کنید.",
                en = "Choose the features you need.",
                ru = "Выберите необходимые возможности.",
                zh = "选择您需要的功能。"
            ),
            modifier = Modifier.padding(top = 8.dp, bottom = 24.dp)
        )

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    localText(fa = "رایگان", en = "Free", ru = "Бесплатно", zh = "免费"),
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    text = localText(
                        fa = "مرزبان، یک Inbound، یک Host، بدون محدودیت IP و با اعتبار هفت روز.",
                        en = "Marzban, one inbound, one host, no IP limit and seven-day validity.",
                        ru = "Marzban, один Inbound, один Host, без ограничения IP и сроком на семь дней.",
                        zh = "Marzban、一个 Inbound、一个 Host、不限制 IP，有效期七天。"
                    ),
                    modifier = Modifier.padding(top = 8.dp)
                )
                Button(
                    onClick = {
                        LicenseRepository.setFree()
                        navController.navigate(Routes.ServerAvailability)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp)
                ) {
                    Text(
                        localText(
                            fa = "ادامه با پلن رایگان",
                            en = "Continue with Free",
                            ru = "Продолжить бесплатно",
                            zh = "继续使用免费方案"
                        )
                    )
                }
            }
        }

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp)
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text("Plus", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = localText(
                        fa = "مدیریت کامل، Relay، مهاجرت، پنل‌ها و Inboundهای پیشرفته.",
                        en = "Full management, relay, migration, panels and advanced inbounds.",
                        ru = "Полное управление, Relay, миграция, панели и расширенные Inbound.",
                        zh = "完整管理、Relay、迁移、面板和高级 Inbound。"
                    ),
                    modifier = Modifier.padding(top = 8.dp)
                )
                OutlinedButton(
                    onClick = { navController.navigate(Routes.PlusBenefits) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp)
                ) {
                    Text(
                        localText(
                            fa = "امکانات Plus و ورود",
                            en = "Plus benefits and access",
                            ru = "Возможности и вход в Plus",
                            zh = "Plus 权益与访问"
                        )
                    )
                }
            }
        }

        OutlinedButton(
            onClick = { navController.navigate(Routes.InfrastructureStore) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 18.dp, bottom = 12.dp)
        ) {
            Text(
                localText(
                    fa = "خرید دامنه و سرور",
                    en = "Buy domain and server",
                    ru = "Купить домен и сервер",
                    zh = "购买域名和服务器"
                )
            )
        }
    }
}
