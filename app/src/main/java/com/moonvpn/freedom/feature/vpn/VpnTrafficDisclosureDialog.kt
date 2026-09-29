package com.moonvpn.freedom.feature.vpn

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import com.moonvpn.freedom.localization.localText

@Composable
internal fun VpnTrafficDisclosureDialog(onAccept: () -> Unit, onDecline: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDecline,
        title = { Text(localText("استفاده از VPN داخلی", "Built-in VPN traffic")) },
        text = { Text(localText(
            "با اتصال، ترافیک اینترنت گوشی از تونل VPN و سرور کانفیگ انتخاب‌شده عبور می‌کند. برنامه برای انتخاب مسیر، IP خروجی و کیفیت اتصال را با درخواست به سرویس‌های آزمون بیرونی بررسی می‌کند. لینک ساب ذخیره‌شده در حافظه رمزگذاری‌شده گوشی نگه داشته می‌شود. مالک سرور و مقصدهای اینترنتی ممکن است ترافیک عبوری از سامانه‌های خود را ببینند. فقط اگر با این استفاده موافقید ادامه دهید.",
            "When connected, device internet traffic travels through the VPN tunnel and the selected configuration server. To choose a path, the app checks the exit IP and connection quality by contacting external test services. Saved subscription links remain in encrypted storage on your device. The server operator and internet destinations may observe traffic passing through their systems. Continue only if you agree."
        )) },
        confirmButton = {
            TextButton(onClick = onAccept) { Text(localText("موافقم؛ ادامه", "Agree and continue")) }
        },
        dismissButton = {
            TextButton(onClick = onDecline) { Text(localText("انصراف", "Cancel")) }
        }
    )
}
