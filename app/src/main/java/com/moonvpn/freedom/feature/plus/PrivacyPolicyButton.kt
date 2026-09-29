package com.moonvpn.freedom.feature.plus

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.moonvpn.freedom.localization.LanguageManager
import com.moonvpn.freedom.localization.localText

@Composable
internal fun PrivacyPolicyButton() {
    val context = LocalContext.current
    val path = if (LanguageManager.selectedLanguage(context) == "en") "/en/privacy" else "/privacy"
    OutlinedButton(
        onClick = {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://moongate.digshop.org$path")))
            }
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(localText("حریم خصوصی و نحوه استفاده از VPN", "Privacy and VPN data use"))
    }
}

@Composable
internal fun AccountDeletionButton(onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(localText("درخواست حذف حساب و داده‌ها", "Request account and data deletion"))
    }
}
