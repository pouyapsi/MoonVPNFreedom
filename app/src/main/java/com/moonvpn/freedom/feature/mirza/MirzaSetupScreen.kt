package com.moonvpn.freedom.feature.mirza

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.moonvpn.freedom.feature.billing.PlusAccessGate
import com.moonvpn.freedom.localization.localText
import com.moonvpn.freedom.ui.components.WizardBackButton

@Composable
fun MirzaSetupScreen(navController: NavController, model: MirzaSetupViewModel = viewModel()) {
    PlusAccessGate(navController, localText("نصب ربات فروش میرزا", "Mirza sales bot installation")) {
        val context = LocalContext.current
        val uri = LocalUriHandler.current
        LaunchedEffect(Unit) { model.initialize(context) }
        Column(Modifier.fillMaxSize().imePadding().navigationBarsPadding()
            .verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            WizardBackButton(navController::popBackStack)
            Text(localText("ربات فروش میرزا • Plus", "Mirza sales bot • Plus"), style = MaterialTheme.typography.headlineSmall)
            Text(localText("نصب رسمی، معرفی ادمین و دریافت لینک ربات؛ سازگار با 3x-ui، پاسارگارد و مرزبان.",
                "Official installation, admin setup and bot link; supports 3x-ui, PasarGuard and Marzban."))
            Text(localText("سرور تازه Ubuntu 22.04/24.04 و دامنه لازم است. این سرور باید جدا از سرور پنل باشد؛ نصب‌کننده Apache، MySQL، PHP و SSL نصب می‌کند و بسته‌های سیستم را به‌روزرسانی می‌کند.",
                "Use a fresh Ubuntu 22.04/24.04 server and domain, separate from your panel server. The installer sets up Apache, MySQL, PHP and SSL and upgrades system packages."))
            Text(localText("پلاس MoonGate شامل خرید لایسنس Pro میرزا نیست؛ امکانات پولی میرزا طبق شرایط سازنده فعال می‌شوند. پنل، تعرفه‌ها و پرداخت بعد از نصب داخل ربات تنظیم می‌شوند.",
                "MoonGate Plus does not purchase a Mirza Pro license. Vendor-paid features require separate activation. Configure panels, prices and payments in the bot after installation."))
            OutlinedButton(onClick = { uri.openUri("https://github.com/mahdiMGF2/mirzabot#-free-vs-pro") }) {
                Text(localText("منبع رسمی و شرایط Pro", "Official source and Pro terms"))
            }
            Text(localText("از BotFather ربات بسازید و با حسابی که ادمین خواهد شد در ربات /start بفرستید. اطلاعات این فرم با AES-GCM و کلید Android Keystore فقط روی همین گوشی ذخیره می‌شوند.",
                "Create a bot with BotFather and send /start from the future admin account. This form is stored only on this phone using AES-GCM and an Android Keystore key."))
            MirzaSetupFields(model.setup, !model.busy, model::edit)
            OutlinedButton(onClick = { model.execute(context, "preflight") }, enabled = !model.busy,
                modifier = Modifier.fillMaxWidth()) { Text(localText("بررسی بدون تغییر سرور", "Check without changing the server")) }
            Row {
                Checkbox(checked = model.confirmed, onCheckedChange = { model.confirmed = it }, enabled = !model.busy)
                Text(localText("تأیید می‌کنم سرور مخصوص ربات است و نصب پیش‌نیازها و اتصال همین ربات به آن مجاز است.",
                    "I confirm this is a dedicated bot server and authorize dependencies and this bot webhook to be installed."))
            }
            Button(onClick = { model.execute(context, "start") },
                enabled = !model.busy && model.confirmed && MirzaValidation.error(model.setup) == null,
                modifier = Modifier.fillMaxWidth()) { Text(localText("نصب / ادامهٔ نصب میرزا", "Install / resume Mirza")) }
            OutlinedButton(onClick = { model.execute(context, "status") }, enabled = !model.busy,
                modifier = Modifier.fillMaxWidth()) { Text(localText("بازیابی وضعیت نصب قبلی", "Recover previous installation status")) }
            TextButton(onClick = model::clearSaved, enabled = !model.busy,
                modifier = Modifier.fillMaxWidth()) { Text(localText("پاک‌کردن اطلاعات ذخیره‌شده", "Forget saved details")) }
            if (model.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            model.result?.let { result ->
                Text(mirzaMessage(result), color = if (result.state == "failed") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                if (result.state == "complete") {
                    result.botUrl?.let { link ->
                        Button(onClick = { uri.openUri(link) }, modifier = Modifier.fillMaxWidth()) {
                            Text(localText("ورود به ربات: @${result.bot}", "Open bot: @${result.bot}"))
                        }
                    }
                }
            }
        }
    }
}
