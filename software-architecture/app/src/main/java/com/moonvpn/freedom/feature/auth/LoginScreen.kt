package com.moonvpn.freedom.feature.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.moonvpn.freedom.data.auth.LocalAuthRepository
import com.moonvpn.freedom.localization.LanguageSelector
import com.moonvpn.freedom.localization.localText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun LoginScreen(onAuthenticated: () -> Unit) {
    val createAccount = remember { !LocalAuthRepository.hasAccount() }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun submit() {
        if (createAccount && password != confirmation) {
            error = localText("رمزهای عبور یکسان نیستند.", "Passwords do not match.")
            return
        }
        scope.launch {
            error = null
            working = true
            val result = runCatching {
                withContext(Dispatchers.Default) {
                    if (createAccount) LocalAuthRepository.register(email, password.toCharArray())
                    else LocalAuthRepository.signIn(email, password.toCharArray())
                }.getOrThrow()
            }
            working = false
            result.fold(
                onSuccess = {
                    password = ""
                    confirmation = ""
                    onAuthenticated()
                },
                onFailure = { failure ->
                    error = failure.message ?: localText("ورود ناموفق بود.", "Sign-in failed.")
                }
            )
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding()
            .navigationBarsPadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        LanguageSelector(modifier = Modifier.padding(bottom = 16.dp))
        Text(
            text = if (createAccount) localText("ساخت حساب کاربری", "Create your account")
            else localText("ورود", "Sign in"),
            style = MaterialTheme.typography.headlineMedium
        )
        Text(
            text = if (createAccount) localText(
                "برای محافظت از اطلاعات ذخیره‌شدهٔ سرورها، یک حساب محلی بسازید.",
                "Create a device-local account to protect your saved server details."
            ) else localText("برای ادامه وارد Moon VPN Freedom شوید.", "Sign in to continue to Moon VPN Freedom."),
            modifier = Modifier.padding(top = 8.dp, bottom = 20.dp)
        )
        OutlinedTextField(
            value = email, onValueChange = { email = it.trim() },
            label = { Text(localText("ایمیل", "Email")) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            singleLine = true, enabled = !working, modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = password, onValueChange = { password = it },
            label = { Text(localText("رمز عبور", "Password")) },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            singleLine = true, enabled = !working,
            supportingText = if (createAccount) {
                { Text(localText("حداقل ۱۰ نویسه شامل حرف بزرگ، حرف کوچک و عدد", "10+ characters with uppercase, lowercase and a number")) }
            } else null,
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
        )
        if (createAccount) {
            OutlinedTextField(
                value = confirmation, onValueChange = { confirmation = it },
                label = { Text(localText("تکرار رمز عبور", "Confirm password")) },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                singleLine = true, enabled = !working,
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
            )
        }
        error?.let {
            Text(text = it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 14.dp))
        }
        Button(
            onClick = ::submit,
            enabled = !working && email.isNotBlank() && password.isNotBlank() && (!createAccount || confirmation.isNotBlank()),
            modifier = Modifier.fillMaxWidth().padding(top = 18.dp)
        ) {
            if (working) CircularProgressIndicator(strokeWidth = 2.dp)
            else Text(if (createAccount) localText("ساخت حساب", "Create account") else localText("ورود", "Sign in"))
        }
        Text(
            text = localText(
                "این ورود فقط از اطلاعات محلی برنامه محافظت می‌کند و Plus را فعال نمی‌کند.",
                "This sign-in protects local app data and does not activate Plus."
            ),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 14.dp)
        )
    }
}
