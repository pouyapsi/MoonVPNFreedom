package com.moonvpn.freedom.feature.auth

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.moonvpn.freedom.localization.localText

@Composable
internal fun EmailVerificationPanel(
    email: String,
    expiresInMinutes: Int,
    loading: Boolean,
    onVerify: (String) -> Unit,
    onResend: () -> Unit,
    onChangeEmail: () -> Unit
) {
    var code by remember(email) { mutableStateOf("") }

    Column {
        Text(localText(
            "کد ارسال‌شده به $email را وارد کنید. کد تا $expiresInMinutes دقیقه معتبر است.",
            "Enter the code sent to $email. It expires in $expiresInMinutes minutes.",
            "Введите код, отправленный на $email. Он действителен $expiresInMinutes минут.",
            "请输入发送到 $email 的验证码。验证码在 $expiresInMinutes 分钟后过期。"
        ))
        OutlinedTextField(
            value = code,
            onValueChange = { code = it.filter(Char::isDigit).take(12) },
            label = { Text(localText("کد تأیید", "Verification code", "Код подтверждения", "验证码")) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
        )
        Button(
            onClick = { onVerify(code) },
            enabled = !loading && code.length >= 4,
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
        ) {
            if (loading) CircularProgressIndicator()
            else Text(localText("تأیید و ورود", "Verify and sign in", "Подтвердить и войти", "验证并登录"))
        }
        OutlinedButton(onClick = onResend, enabled = !loading, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Text(localText("ارسال دوباره کد", "Resend code", "Отправить код повторно", "重新发送验证码"))
        }
        OutlinedButton(onClick = onChangeEmail, enabled = !loading, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Text(localText("اصلاح ایمیل", "Change email", "Изменить адрес", "更换邮箱"))
        }
    }
}
