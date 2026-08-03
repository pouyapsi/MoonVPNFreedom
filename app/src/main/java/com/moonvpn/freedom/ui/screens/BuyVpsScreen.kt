package com.moonvpn.freedom.ui.screens

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Patterns
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.moonvpn.freedom.data.model.Constants
import com.moonvpn.freedom.billing.TonWalletLauncher
import com.moonvpn.freedom.data.remote.StoreOrder
import com.moonvpn.freedom.data.remote.StoreOrderService
import com.moonvpn.freedom.localization.localText
import com.moonvpn.freedom.ui.components.WizardBackButton
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope

private enum class PurchaseProduct(val usdPrice: Int) {
    SERVER(20),
    DOMAIN(6)
}

@Composable
fun BuyVpsScreen(
    onBackClick: () -> Unit,
    onOrderSubmitted: () -> Unit
) {
    val context = LocalContext.current
    var product by remember { mutableStateOf(PurchaseProduct.SERVER) }
    var email by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var order by remember { mutableStateOf<StoreOrder?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val orderService = remember { StoreOrderService() }

    val productName = when (product) {
        PurchaseProduct.SERVER -> localText("سرور خارجی", "Foreign VPS", "Зарубежный VPS", "海外 VPS")
        PurchaseProduct.DOMAIN -> localText("دامنه", "Domain", "Домен", "域名")
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        WizardBackButton(onBackClick)
        Text(
            localText(
                "خرید سرور و دامنه",
                "Buy a server or domain",
                "Покупка сервера или домена",
                "购买服务器或域名"
            ),
            style = MaterialTheme.typography.headlineSmall
        )
        Text(
            localText(
                "نوع محصول را انتخاب کنید. مبلغ نهایی به معادل لحظه‌ای TON محاسبه و پیش از پرداخت تأیید می‌شود.",
                "Choose a product. Its final TON amount is calculated at the current rate and confirmed before payment.",
                "Выберите продукт. Итоговая сумма в TON рассчитывается по текущему курсу перед оплатой.",
                "请选择产品。最终 TON 金额将在付款前按当前汇率确认。"
            )
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = product == PurchaseProduct.SERVER,
                onClick = {
                    product = PurchaseProduct.SERVER
                    order = null
                },
                label = { Text(localText("سرور — 20 دلار", "Server — $20", "Сервер — $20", "服务器 — $20")) },
                modifier = Modifier.weight(1f)
            )
            FilterChip(
                selected = product == PurchaseProduct.DOMAIN,
                onClick = {
                    product = PurchaseProduct.DOMAIN
                    order = null
                },
                label = { Text(localText("دامنه — 6 دلار", "Domain — $6", "Домен — $6", "域名 — $6")) },
                modifier = Modifier.weight(1f)
            )
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(productName, style = MaterialTheme.typography.titleMedium)
                Text("USD: $${product.usdPrice}")
                Text("TON wallet: ${Constants.TON_WALLET_ADDRESS}")
            }
        }

        OutlinedTextField(
            value = email,
            onValueChange = { email = it.trim() },
            label = { Text(localText("ایمیل تحویل", "Delivery email", "Email для доставки", "交付邮箱")) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        if (product == PurchaseProduct.DOMAIN) {
            Text(
                localText(
                    "نام کاربری و رمز عبور ورود به سایت تنظیمات دامنهٔ شما به همین ایمیل ارسال خواهد شد.",
                    "The username and password for your domain-management website will be sent to this email address.",
                    "Имя пользователя и пароль для сайта управления доменом будут отправлены на этот адрес электронной почты.",
                    "域名管理网站的用户名和密码将发送到此电子邮件地址。"
                ),
                color = MaterialTheme.colorScheme.primary
            )
        }
        OutlinedTextField(
            value = note,
            onValueChange = { note = it },
            label = {
                Text(
                    if (product == PurchaseProduct.DOMAIN) {
                        localText("نام دامنهٔ پیشنهادی", "Preferred domain name", "Желаемое доменное имя", "首选域名")
                    } else {
                        localText("توضیحات اختیاری سرور", "Optional server notes", "Пожелания к серверу", "服务器备注")
                    }
                )
            },
            modifier = Modifier.fillMaxWidth()
        )

        order?.let { current ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        localText(
                            "اطلاعات پرداخت TON",
                            "TON payment details",
                            "Данные платежа TON",
                            "TON 付款信息"
                        ),
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text("Amount: ${"%.9f".format(current.amountTon)} TON")
                    Text("TON/USD: ${current.tonUsd}")
                    Text("Wallet: ${current.wallet}")
                    Text("Tag / Comment: ${current.memo}")
                    OutlinedButton(
                        onClick = {
                            copyToClipboard(context, "TON wallet", current.wallet)
                            Toast.makeText(context, localText("آدرس کیف پول کپی شد.", "Wallet address copied.", "Адрес кошелька скопирован.", "钱包地址已复制。"), Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(localText("کپی آدرس کیف پول", "Copy wallet address", "Копировать адрес кошелька", "复制钱包地址"))
                    }
                    OutlinedButton(
                        onClick = {
                            copyToClipboard(context, "TON payment tag", current.memo)
                            Toast.makeText(context, localText("تگ پرداخت کپی شد.", "Payment tag copied.", "Комментарий платежа скопирован.", "付款备注已复制。"), Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(localText("کپی تگ پرداخت", "Copy payment tag", "Копировать комментарий", "复制付款备注"))
                    }
                    Text(
                        localText(
                            "کامنت باید دقیقاً همراه پرداخت ارسال شود.",
                            "The comment must be included exactly as shown.",
                            "Комментарий должен быть отправлен без изменений.",
                            "付款时必须原样填写备注。"
                        ),
                        color = MaterialTheme.colorScheme.error
                    )
                    Text("Status: ${current.status}")
                }
            }

            Button(
                onClick = {
                    val opened = TonWalletLauncher.launch(
                        context, current.wallet, current.amountTon, current.memo
                    )
                    if (!opened) {
                        Toast.makeText(
                            context,
                            localText(
                                "کیف پول TON یا مرورگر قابل‌استفاده پیدا نشد.",
                                "No TON wallet or usable browser was found.",
                                "Не найден TON-кошелёк или доступный браузер.",
                                "未找到 TON 钱包或可用的浏览器。"
                            ),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(localText("پرداخت با TON", "Pay with TON", "Оплатить TON", "使用 TON 支付"))
            }

            Button(
                enabled = !loading && current.status != "paid",
                onClick = {
                    loading = true
                    error = null
                    scope.launch {
                        runCatching { orderService.verify(current.id) }
                            .onSuccess { order = it }
                            .onFailure { error = it.message }
                        loading = false
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    localText(
                        "بررسی پرداخت",
                        "Check payment",
                        "Проверить платёж",
                        "检查付款"
                    )
                )
            }
        }

        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (loading) CircularProgressIndicator()

        Button(
            enabled = Patterns.EMAIL_ADDRESS.matcher(email).matches(),
            onClick = {
                if (order == null) {
                    loading = true
                    error = null
                    scope.launch {
                        runCatching {
                            orderService.create(product.name.lowercase(), email, note)
                        }.onSuccess {
                            order = it
                        }.onFailure {
                            error = it.message
                        }
                        loading = false
                    }
                    return@Button
                }
                val current = order ?: return@Button
                if (current.status != "paid") {
                    error = localText(
                        "ابتدا پرداخت را انجام دهید و دکمهٔ بررسی پرداخت را بزنید.",
                        "Pay first, then use Check payment.",
                        "Сначала оплатите, затем нажмите «Проверить платёж».",
                        "请先付款，然后点击“检查付款”。"
                    )
                    return@Button
                }
                val subject = "MoonVPN order: $productName"
                val body = """
                    Order ID: ${current.id}
                    Product: $productName
                    USD price: $${product.usdPrice}
                    TON amount: ${current.amountTon}
                    Payment tag: ${current.memo}
                    Customer email: $email
                    Notes: ${note.ifBlank { "-" }}
                """.trimIndent()
                val intent = Intent(
                    Intent.ACTION_SENDTO,
                    Uri.parse(
                        "mailto:${Constants.SUPPORT_EMAIL}" +
                            "?subject=${Uri.encode(subject)}&body=${Uri.encode(body)}"
                    )
                )
                try {
                    context.startActivity(Intent.createChooser(intent, null))
                    onOrderSubmitted()
                } catch (_: ActivityNotFoundException) {
                    Toast.makeText(
                        context,
                        localText(
                            "برنامهٔ ایمیل روی دستگاه پیدا نشد.",
                            "No email app was found.",
                            "Почтовое приложение не найдено.",
                            "未找到邮件应用。"
                        ),
                        Toast.LENGTH_LONG
                    ).show()
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                if (order == null) {
                    localText(
                        "محاسبه مبلغ TON",
                        "Calculate TON amount",
                        "Рассчитать сумму TON",
                        "计算 TON 金额"
                    )
                } else {
                    localText(
                        "ارسال درخواست خرید",
                        "Send purchase request",
                        "Отправить заявку",
                        "发送购买请求"
                    )
                }
            )
        }
    }
}

private fun copyToClipboard(context: Context, label: String, value: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
}
