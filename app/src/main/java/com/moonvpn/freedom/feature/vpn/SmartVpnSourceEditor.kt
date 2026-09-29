package com.moonvpn.freedom.feature.vpn

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.moonvpn.freedom.localization.localText

@Composable
internal fun SmartVpnSourceEditor(
    entries: List<SavedSubscription>,
    selectedId: String?,
    source: String,
    sourceVisible: Boolean,
    enabled: Boolean,
    onSourceChange: (String) -> Unit,
    onSelect: (SavedSubscription) -> Unit,
    onToggleVisibility: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SmartVpnSubscriptionSelector(
            entries = entries,
            selectedId = selectedId,
            enabled = enabled,
            onSelect = onSelect
        )
        OutlinedTextField(
            value = source,
            onValueChange = onSourceChange,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
            minLines = 2,
            maxLines = 5,
            label = {
                Text(localText(
                    "لینک ساب یا کانفیگ‌ها",
                    "Subscription URL or configurations"
                ))
            },
            supportingText = {
                Text(localText(
                    "لینک HTTPS یا کانفیگ‌های VLESS، VMess، Trojan و Shadowsocks را وارد کنید.",
                    "Paste an HTTPS subscription or VLESS, VMess, Trojan, and Shadowsocks configurations."
                ))
            },
            visualTransformation = if (sourceVisible) {
                VisualTransformation.None
            } else {
                PasswordVisualTransformation()
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
        )
        OutlinedButton(
            onClick = onToggleVisibility,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (sourceVisible) {
                localText("مخفی‌کردن ساب", "Hide subscription")
            } else {
                localText("نمایش ساب", "Show subscription")
            })
        }
    }
}
