package com.moonvpn.freedom.feature.server

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.moonvpn.freedom.localization.localText
import com.moonvpn.freedom.navigation.Routes
import com.moonvpn.freedom.ui.components.WizardBackButton
import com.moonvpn.freedom.data.repository.ServerRepository

@Composable
fun ServerAvailabilityScreen(navController: NavController) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        WizardBackButton(navController::popBackStack)
        Text(
            text = localText(
                fa = "آیا از قبل سرور دارید؟",
                en = "Do you already have a server?",
                ru = "У вас уже есть сервер?",
                zh = "您已经有服务器了吗？"
            ),
            style = MaterialTheme.typography.headlineSmall
        )

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 24.dp)
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    localText(
                        fa = "سرور دارم",
                        en = "I have a server",
                        ru = "У меня есть сервер",
                        zh = "我有服务器"
                    ),
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    localText(
                        fa = "از VPS خودتان استفاده کنید.",
                        en = "Use your own VPS.",
                        ru = "Используйте собственный VPS.",
                        zh = "使用您自己的 VPS。"
                    ),
                    modifier = Modifier.padding(top = 6.dp)
                )
                Button(
                    onClick = {
                        ServerRepository.beginNewServer()
                        navController.navigate(Routes.ServerSetup)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp)
                ) {
                    Text(
                        localText(
                            fa = "ورود اطلاعات سرور",
                            en = "Enter server details",
                            ru = "Ввести данные сервера",
                            zh = "输入服务器信息"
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
                Text(
                    localText(
                        fa = "سرور یا دامنه نیاز دارم",
                        en = "I need a server or domain",
                        ru = "Мне нужен сервер или домен",
                        zh = "我需要服务器或域名"
                    ),
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    localText(
                        fa = "در این بخش می‌توانید سرور خارجی یا دامنه سفارش دهید.",
                        en = "Order a foreign VPS or a domain in this section.",
                        ru = "Здесь можно заказать зарубежный VPS или домен.",
                        zh = "您可以在此订购海外 VPS 或域名。"
                    ),
                    modifier = Modifier.padding(top = 6.dp)
                )
                OutlinedButton(
                    onClick = { navController.navigate(Routes.InfrastructureStore) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp)
                ) {
                    Text(
                        localText(
                            fa = "خرید سرور یا دامنه",
                            en = "Buy a server or domain",
                            ru = "Купить сервер или домен",
                            zh = "购买服务器或域名"
                        )
                    )
                }
            }
        }
    }
}
