package com.moonvpn.freedom.feature.billing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.moonvpn.freedom.data.license.LicenseRepository
import com.moonvpn.freedom.data.license.LicenseStatus
import com.moonvpn.freedom.localization.localText

@Composable
fun PlusStatusScreen(
    onContinue: () -> Unit
) {
    val status = LicenseRepository.getStatus()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {

        when (status) {

            LicenseStatus.PLUS_ACTIVE -> {
                Text(localText("Plus فعال است", "Plus is active", "Plus активен", "Plus 已激活"))

                Button(
                    onClick = onContinue,
                    modifier = Modifier.padding(top = 20.dp)
                ) {
                    Text(localText("ادامه", "Continue", "Продолжить", "继续"))
                }
            }

            LicenseStatus.PLUS_EXPIRED -> {
                Text(
                    localText(
                        "اعتبار Plus شما پایان یافته است.",
                        "Your Plus license has expired.",
                        "Срок действия Plus истёк.",
                        "您的 Plus 已过期。"
                    )
                )
            }

            LicenseStatus.FREE -> {
                Text(localText("پلن رایگان", "Free plan", "Бесплатный тариф", "免费方案"))
            }

            LicenseStatus.INACTIVE -> {
                Text(
                    localText(
                        "مجوز غیرفعال است",
                        "License is inactive",
                        "Лицензия неактивна",
                        "许可证未激活"
                    )
                )
            }
        }
    }
}
