package com.moonvpn.freedom.feature.auth

import android.util.Patterns
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.moonvpn.freedom.data.auth.AuthResult
import com.moonvpn.freedom.data.auth.AuthService
import com.moonvpn.freedom.data.auth.AuthSessionRepository
import com.moonvpn.freedom.data.license.LicenseRepository
import com.moonvpn.freedom.data.sync.AccountServerSyncService
import com.moonvpn.freedom.localization.localText
import com.moonvpn.freedom.ui.components.WizardBackButton
import kotlinx.coroutines.launch

@Composable
fun AccountLoginScreen(
    onAuthenticated: (hasPlus: Boolean) -> Unit,
    onBack: () -> Unit
) {
    val savedSession = remember { AuthSessionRepository.current() }
    var createAccount by remember { mutableStateOf(false) }
    var identifier by remember {
        mutableStateOf(savedSession?.email?.ifBlank { savedSession.username }.orEmpty())
    }
    var email by remember { mutableStateOf(savedSession?.email.orEmpty()) }
    var username by remember { mutableStateOf(savedSession?.username.orEmpty()) }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var confirmPasswordVisible by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var pendingEmail by remember { mutableStateOf<String?>(null) }
    var codeExpiresInMinutes by remember { mutableStateOf(15) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(savedSession?.userId, LicenseRepository.isPlus()) {
        if (savedSession != null && LicenseRepository.isPlus()) {
            onAuthenticated(true)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        WizardBackButton(onBack)
        if (pendingEmail != null) {
            Text(localText("تأیید ایمیل", "Verify email", "Подтвердить адрес", "验证邮箱"), style = MaterialTheme.typography.headlineMedium)
            EmailVerificationPanel(
                email = pendingEmail.orEmpty(),
                expiresInMinutes = codeExpiresInMinutes,
                loading = loading,
                onVerify = { code ->
                    loading = true
                    error = null
                    scope.launch {
                        when (val result = AuthService.verifyEmail(pendingEmail.orEmpty(), code)) {
                            is AuthResult.Success -> {
                                AuthSessionRepository.save(result.response)
                                AccountServerSyncService.synchronize()
                                loading = false
                                onAuthenticated(result.response.plan.equals("plus", ignoreCase = true))
                            }
                            is AuthResult.Failed -> { loading = false; error = result.message }
                            is AuthResult.PendingVerification -> { loading = false }
                        }
                    }
                },
                onResend = {
                    loading = true
                    error = null
                    scope.launch {
                        when (val result = AuthService.resendCode(pendingEmail.orEmpty())) {
                            is AuthResult.PendingVerification -> { codeExpiresInMinutes = result.expiresInMinutes; loading = false }
                            is AuthResult.Failed -> { loading = false; error = result.message }
                            is AuthResult.Success -> { loading = false }
                        }
                    }
                },
                onChangeEmail = { pendingEmail = null }
            )
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            return@Column
        }
        Text(
            text = if (createAccount) {
                localText("ساخت حساب MoonGate", "Create MoonGate account", "Создать аккаунт MoonGate", "创建 MoonGate 账户")
            } else {
                localText("ورود به MoonGate", "Sign in to MoonGate", "Войти в MoonGate", "登录 MoonGate")
            },
            style = MaterialTheme.typography.headlineMedium
        )
        Text(
            localText(
                "برای استفاده از Plus وارد حساب شوید. هزینه کاربران عادی ۴ GRAM برای هر ۳۰ روز است.",
                "Sign in to use Plus. The standard subscription is 4 GRAM for every 30 days.",
                "Войдите для доступа к Plus. Обычная подписка стоит 4 GRAM за 30 дней.",
                "登录以使用 Plus。普通订阅每 30 天收费 4 GRAM。"
            )
        )

        if (createAccount) {
            OutlinedTextField(
                value = email,
                onValueChange = { email = it; error = null },
                label = { Text(localText("ایمیل", "Email", "Эл. почта", "电子邮箱")) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = username,
                onValueChange = { username = it; error = null },
                label = { Text(localText("نام کاربری", "Username", "Имя пользователя", "用户名")) },
                supportingText = { Text(localText("حداقل ۳ حرف انگلیسی یا عدد", "At least 3 letters or numbers", "Минимум 3 символа", "至少 3 个字符")) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            OutlinedTextField(
                value = identifier,
                onValueChange = { identifier = it; error = null },
                label = { Text(localText("ایمیل یا نام کاربری", "Email or username", "Эл. почта или имя пользователя", "邮箱或用户名")) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        OutlinedTextField(
            value = password,
            onValueChange = { password = it; error = null },
            label = { Text(localText("رمز عبور", "Password", "Пароль", "密码")) },
            visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(
                keyboardType = if (passwordVisible) KeyboardType.Text else KeyboardType.Password
            ),
            trailingIcon = {
                TextButton(onClick = { passwordVisible = !passwordVisible }) {
                    Text(if (passwordVisible) localText("مخفی", "Hide", "Hide", "Hide") else localText("نمایش", "Show", "Show", "Show"))
                }
            },
            supportingText = { Text(localText("حداقل ۱۰ کاراکتر", "At least 10 characters", "Минимум 10 символов", "至少 10 个字符")) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        if (createAccount) {
            OutlinedTextField(
                value = confirmPassword,
                onValueChange = { confirmPassword = it; error = null },
                label = { Text(localText("تکرار رمز عبور", "Confirm password", "Повторите пароль", "确认密码")) },
                visualTransformation = if (confirmPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (confirmPasswordVisible) KeyboardType.Text else KeyboardType.Password
                ),
                trailingIcon = {
                    TextButton(onClick = { confirmPasswordVisible = !confirmPasswordVisible }) {
                        Text(if (confirmPasswordVisible) localText("مخفی", "Hide", "Hide", "Hide") else localText("نمایش", "Show", "Show", "Show"))
                    }
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

        Button(
            enabled = !loading,
            onClick = {
                val validationError = when {
                    password.length < 10 -> localText("رمز عبور باید حداقل ۱۰ کاراکتر باشد.", "Password must contain at least 10 characters.", "Пароль должен содержать минимум 10 символов.", "密码至少需要 10 个字符。")
                    createAccount && !Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches() -> localText("ایمیل معتبر وارد کنید.", "Enter a valid email address.", "Введите корректный адрес электронной почты.", "请输入有效的电子邮箱。")
                    createAccount && !Regex("[A-Za-z0-9][A-Za-z0-9_.-]{2,31}").matches(username.trim()) -> localText("نام کاربری معتبر وارد کنید.", "Enter a valid username.", "Введите корректное имя пользователя.", "请输入有效的用户名。")
                    createAccount && password != confirmPassword -> localText("تکرار رمز عبور یکسان نیست.", "Passwords do not match.", "Пароли не совпадают.", "两次输入的密码不一致。")
                    !createAccount && identifier.isBlank() -> localText("ایمیل یا نام کاربری را وارد کنید.", "Enter your email or username.", "Введите эл. почту или имя пользователя.", "请输入邮箱或用户名。")
                    else -> null
                }
                if (validationError != null) {
                    error = validationError
                    return@Button
                }
                loading = true
                error = null
                scope.launch {
                    val result = if (createAccount) {
                        AuthService.register(email, username, password)
                    } else {
                        AuthService.login(identifier, password)
                    }
                    when (result) {
                        is AuthResult.Success -> {
                            AuthSessionRepository.save(result.response)
                            AccountServerSyncService.synchronize()
                            loading = false
                            onAuthenticated(result.response.plan.equals("plus", ignoreCase = true))
                        }
                        is AuthResult.Failed -> {
                            loading = false
                            if (!createAccount && result.httpStatus == 412 &&
                                Patterns.EMAIL_ADDRESS.matcher(identifier.trim()).matches()
                            ) {
                                pendingEmail = identifier.trim()
                            } else {
                                error = result.message
                            }
                        }
                        is AuthResult.PendingVerification -> {
                            pendingEmail = result.email
                            codeExpiresInMinutes = result.expiresInMinutes
                            loading = false
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            if (loading) CircularProgressIndicator()
            else Text(if (createAccount) localText("ساخت حساب", "Create account", "Создать аккаунт", "创建账户") else localText("ورود", "Sign in", "Войти", "登录"))
        }

        OutlinedButton(
            onClick = {
                createAccount = !createAccount
                error = null
            },
            enabled = !loading,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                if (createAccount) localText("حساب دارم؛ ورود", "I have an account; sign in", "У меня есть аккаунт", "已有账户；登录")
                else localText("ساخت حساب جدید", "Create a new account", "Создать новый аккаунт", "创建新账户")
            )
        }
    }
}
