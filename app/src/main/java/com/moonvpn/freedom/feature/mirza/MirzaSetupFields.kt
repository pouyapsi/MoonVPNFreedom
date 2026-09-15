package com.moonvpn.freedom.feature.mirza

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import com.moonvpn.freedom.localization.localText

@Composable
fun MirzaSetupFields(value: MirzaSetup, enabled: Boolean, onChange: (MirzaSetup) -> Unit) {
    MirzaField(localText("آی‌پی سرور مخصوص ربات", "Dedicated bot server IP"), value.host, enabled, KeyboardType.Ascii) {
        onChange(MirzaSetup(it, value.port, value.password, value.domain, value.token, value.adminId))
    }
    MirzaField(localText("پورت SSH", "SSH port"), value.port, enabled, KeyboardType.Number) {
        onChange(MirzaSetup(value.host, it, value.password, value.domain, value.token, value.adminId))
    }
    MirzaField(localText("رمز SSH کاربر root", "Root SSH password"), value.password, enabled, KeyboardType.Password, true) {
        onChange(MirzaSetup(value.host, value.port, it, value.domain, value.token, value.adminId))
    }
    MirzaField(localText("دامنهٔ ربات، مانند bot.example.com", "Bot domain, e.g. bot.example.com"), value.domain, enabled, KeyboardType.Uri) {
        onChange(MirzaSetup(value.host, value.port, value.password, it, value.token, value.adminId))
    }
    MirzaField(localText("توکن ربات از BotFather", "BotFather bot token"), value.token, enabled, KeyboardType.Password, true) {
        onChange(MirzaSetup(value.host, value.port, value.password, value.domain, it, value.adminId))
    }
    MirzaField(localText("شناسهٔ عددی شخص ادمین", "Admin personal numeric ID"), value.adminId, enabled, KeyboardType.Number) {
        onChange(MirzaSetup(value.host, value.port, value.password, value.domain, value.token, it))
    }
}

@Composable
private fun MirzaField(
    label: String, text: String, enabled: Boolean, keyboard: KeyboardType,
    secret: Boolean = false, changed: (String) -> Unit
) {
    OutlinedTextField(value = text, onValueChange = changed, label = { Text(label) },
        singleLine = true, enabled = enabled, modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(keyboardType = keyboard, autoCorrectEnabled = false),
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None)
}
