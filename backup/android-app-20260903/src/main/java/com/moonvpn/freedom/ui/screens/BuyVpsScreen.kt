package com.moonvpn.freedom.ui.screens

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Patterns
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.moonvpn.freedom.billing.TonWalletLauncher
import com.moonvpn.freedom.data.model.Constants
import com.moonvpn.freedom.data.remote.ServerPlan
import com.moonvpn.freedom.data.remote.StaticServerCatalogue
import com.moonvpn.freedom.data.remote.StoreOrder
import com.moonvpn.freedom.data.remote.StoreOrderService
import com.moonvpn.freedom.localization.localText
import com.moonvpn.freedom.ui.components.WizardBackButton
import kotlinx.coroutines.launch

private enum class PurchaseProduct { SERVER, DOMAIN }

@Composable
fun BuyVpsScreen(
    onBackClick: () -> Unit,
    onOrderSubmitted: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val orderService = remember { StoreOrderService() }
    var product by remember { mutableStateOf(PurchaseProduct.SERVER) }
    var plans by remember { mutableStateOf(emptyList<ServerPlan>()) }
    var selectedProvider by remember { mutableStateOf<String?>(null) }
    var providerMenuExpanded by remember { mutableStateOf(false) }
    var selectedPlan by remember { mutableStateOf<ServerPlan?>(null) }
    var email by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var order by remember { mutableStateOf<StoreOrder?>(null) }
    var loading by remember { mutableStateOf(false) }
    var catalogueLoading by remember { mutableStateOf(true) }
    var usingStaticCatalogue by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        runCatching { orderService.serverPlans() }
            .onSuccess {
                plans = it.ifEmpty {
                    usingStaticCatalogue = true
                    StaticServerCatalogue.plans
                }
            }
            .onFailure {
                plans = StaticServerCatalogue.plans
                usingStaticCatalogue = true
            }
        catalogueLoading = false
    }

    val providers = remember(plans) { plans.map(ServerPlan::provider).distinct() }
    val visiblePlans = remember(plans, selectedProvider) {
        plans.filter { selectedProvider == null || it.provider == selectedProvider }
    }
    val productName = if (product == PurchaseProduct.SERVER) {
        selectedPlan?.let { "${it.provider} ${it.name}" }
            ?: localText("سرور خارجی", "Foreign VPS", "Зарубежный VPS", "海外 VPS")
    } else {
        localText("دامنه", "Domain", "Домен", "域名")
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        WizardBackButton(onBackClick)
        Text(
            localText("خرید سرور و دامنه", "Buy a server or domain", "Купить сервер или домен", "购买服务器或域名"),
            style = MaterialTheme.typography.headlineSmall
        )
        Text(localText(
            "قیمت نهایی پیش از پرداخت تأیید و سپس با نرخ لحظه‌ای به GRAM (Toncoin) تبدیل می‌شود.",
            "The final price is confirmed before payment, then converted to GRAM (Toncoin) at the current rate.",
            "Итоговая цена подтверждается до оплаты и пересчитывается в GRAM (Toncoin) по текущему курсу.",
            "最终价格将在付款前确认，并按当前汇率换算为 GRAM（Toncoin）。"
        ))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = product == PurchaseProduct.SERVER,
                onClick = { product = PurchaseProduct.SERVER; order = null },
                label = { Text(localText("سرور", "Server", "Сервер", "服务器")) },
                modifier = Modifier.weight(1f)
            )
            FilterChip(
                selected = product == PurchaseProduct.DOMAIN,
                onClick = { product = PurchaseProduct.DOMAIN; order = null },
                label = { Text(localText("دامنه — ۶ دلار", "Domain — $6", "Домен — $6", "域名 — $6")) },
                modifier = Modifier.weight(1f)
            )
        }

        if (product == PurchaseProduct.SERVER) {
            Text(localText(
                "${plans.size} پلن قابل سفارش؛ قیمت نمایش‌داده‌شده شامل ۳۰٪ هزینه خدمات است.",
                "${plans.size} orderable plans; displayed prices include the 30% service margin.",
                "Доступно планов: ${plans.size}; цена включает сервисную наценку 30%.",
                "${plans.size} 个可订购方案；显示价格已包含 30% 服务费。"
            ), color = MaterialTheme.colorScheme.secondary)
            if (usingStaticCatalogue) {
                Text(localText(
                    "فهرست پایه نمایش داده شده است؛ موجودی نهایی هنگام ثبت سفارش دوباره تأیید می‌شود.",
                    "The fallback catalogue is shown; final availability is confirmed when ordering.",
                    "Показан резервный каталог; наличие подтверждается при оформлении заказа.",
                    "当前显示备用目录；下单时将再次确认最终库存。"
                ), color = MaterialTheme.colorScheme.primary)
            }
            Box(Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { providerMenuExpanded = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            selectedProvider ?: localText(
                                "همه ارائه‌دهنده‌ها",
                                "All providers",
                                "Все провайдеры",
                                "全部供应商"
                            )
                        )
                        Text("▼")
                    }
                }
                DropdownMenu(
                    expanded = providerMenuExpanded,
                    onDismissRequest = { providerMenuExpanded = false },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    DropdownMenuItem(
                        text = {
                            Text(localText(
                                "همه ارائه‌دهنده‌ها (${plans.size})",
                                "All providers (${plans.size})",
                                "Все провайдеры (${plans.size})",
                                "全部供应商（${plans.size}）"
                            ))
                        },
                        onClick = {
                            selectedProvider = null
                            selectedPlan = null
                            order = null
                            error = null
                            providerMenuExpanded = false
                        }
                    )
                    providers.forEach { provider ->
                        DropdownMenuItem(
                            text = { Text("$provider (${plans.count { it.provider == provider }})") },
                            onClick = {
                                selectedProvider = provider
                                selectedPlan = null
                                order = null
                                error = null
                                providerMenuExpanded = false
                            }
                        )
                    }
                }
            }
            if (catalogueLoading) CircularProgressIndicator()
            visiblePlans.forEach { plan ->
                val selected = selectedPlan?.sku == plan.sku
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            selectedPlan = plan
                            order = null
                            error = null
                        },
                    colors = CardDefaults.cardColors(
                        containerColor = if (selected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        }
                    )
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = selected, onClick = null)
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text("${plan.provider} • ${plan.name}", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "${plan.cpu} vCPU • ${formatMemory(plan.memoryGb)} GB • ${plan.diskGb} GB • ${plan.traffic}",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                compactLocations(plan.locations),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (plan.recommendedForIran) {
                                Text(
                                    localText("مناسب ایران", "Recommended for Iran", "Для Ирана", "适合伊朗"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                "$${"%.2f".format(plan.usdPrice)}",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                localText("ماهانه", "/ month", "/ месяц", "/ 月"),
                                style = MaterialTheme.typography.labelSmall
                            )
                            Text(
                                localText(
                                    "پایه $${"%.2f".format(plan.providerUsdPrice)}",
                                    "Base $${"%.2f".format(plan.providerUsdPrice)}",
                                    "База $${"%.2f".format(plan.providerUsdPrice)}",
                                    "基础 $${"%.2f".format(plan.providerUsdPrice)}"
                                ),
                                style = MaterialTheme.typography.labelSmall
                            )
                            Text(
                                "+30%  $${"%.2f".format(plan.serviceFeeUsd)}",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }
        } else {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(productName, style = MaterialTheme.typography.titleMedium)
                    Text("USD: $6.00")
                    Text(localText(
                        "نام کاربری و رمز ورود به سایت تنظیمات دامنه به ایمیل شما ارسال خواهد شد.",
                        "The username and password for the domain-management website will be sent to your email.",
                        "Логин и пароль для управления доменом будут отправлены на вашу почту.",
                        "域名管理网站的用户名和密码将发送到您的邮箱。"
                    ))
                }
            }
        }

        OutlinedTextField(
            value = email,
            onValueChange = { email = it.trim(); order = null },
            label = { Text(localText("ایمیل تحویل", "Delivery email", "Email для доставки", "交付邮箱")) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = note,
            onValueChange = { note = it; order = null },
            label = { Text(if (product == PurchaseProduct.DOMAIN) {
                localText("نام دامنه پیشنهادی", "Preferred domain name", "Желаемое имя домена", "首选域名")
            } else {
                localText("توضیحات اختیاری", "Optional notes", "Примечания", "可选备注")
            }) },
            modifier = Modifier.fillMaxWidth()
        )

        Text(
            localText(
                "کارمزد شبکه GRAM (Toncoin) هنگام ارسال توسط کیف پول به مبلغ سفارش اضافه می‌شود و بر عهده خریدار است.",
                "The GRAM (Toncoin) network fee is added by the wallet on top of the order amount and is paid by the buyer.",
                "Комиссия сети GRAM (Toncoin) добавляется кошельком к сумме заказа и оплачивается покупателем.",
                "GRAM（Toncoin）网络费由钱包在订单金额之外另行收取，并由买家承担。"
            ),
            color = MaterialTheme.colorScheme.secondary
        )

        order?.let { current ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(localText("اطلاعات پرداخت GRAM (Toncoin)", "GRAM (Toncoin) payment details", "Оплата GRAM (Toncoin)", "GRAM（Toncoin）付款信息"), style = MaterialTheme.typography.titleMedium)
                    Text("Product: $productName")
                    Text("USD: $${"%.2f".format(current.usdPrice)}")
                    Text("Amount: ${"%.9f".format(current.amountTon)} GRAM (Toncoin)")
                    Text("GRAM (Toncoin)/USD: ${current.tonUsd}")
                    Text(localText(
                        "برداشت نهایی کیف پول = مبلغ بالا + کارمزد شبکه",
                        "Final wallet debit = amount above + network fee",
                        "Итоговое списание = сумма выше + комиссия сети",
                        "钱包最终扣款 = 上述金额 + 网络费"
                    ))
                    Text("Wallet: ${current.wallet}")
                    Text("Tag / Comment: ${current.memo}")
                    OutlinedButton(onClick = {
                        copyToClipboard(context, "GRAM (Toncoin) wallet", current.wallet)
                        Toast.makeText(context, localText("آدرس کیف پول کپی شد.", "Wallet copied.", "Адрес скопирован.", "钱包地址已复制。"), Toast.LENGTH_SHORT).show()
                    }, modifier = Modifier.fillMaxWidth()) { Text(localText("کپی آدرس کیف پول", "Copy wallet", "Копировать адрес", "复制钱包")) }
                    OutlinedButton(onClick = {
                        copyToClipboard(context, "GRAM (Toncoin) payment tag", current.memo)
                        Toast.makeText(context, localText("تگ کپی شد.", "Tag copied.", "Тег скопирован.", "标签已复制。"), Toast.LENGTH_SHORT).show()
                    }, modifier = Modifier.fillMaxWidth()) { Text(localText("کپی تگ پرداخت", "Copy payment tag", "Копировать тег", "复制付款标签")) }
                    Text(localText("تگ باید دقیقاً همراه پرداخت ارسال شود.", "Include the tag exactly as shown.", "Укажите тег без изменений.", "付款时必须原样填写标签。"), color = MaterialTheme.colorScheme.error)
                    Text("Status: ${current.status}")
                    Button(onClick = {
                        if (!TonWalletLauncher.launch(context, current.wallet, current.amountTon, current.memo)) {
                            Toast.makeText(context, localText("کیف پول GRAM (Toncoin) یا مرورگر پیدا نشد.", "No GRAM (Toncoin) wallet or browser was found.", "Кошелёк GRAM (Toncoin) не найден.", "未找到 GRAM（Toncoin）钱包。"), Toast.LENGTH_LONG).show()
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Text(localText("پرداخت با GRAM (Toncoin)", "Pay with GRAM (Toncoin)", "Оплатить GRAM (Toncoin)", "使用 GRAM（Toncoin）支付")) }
                    Button(
                        enabled = !loading && current.status != "paid",
                        onClick = {
                            loading = true; error = null
                            scope.launch {
                                runCatching { orderService.verify(current.id) }
                                    .onSuccess { order = it }
                                    .onFailure { error = it.message }
                                loading = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(localText("بررسی پرداخت", "Check payment", "Проверить платёж", "检查付款")) }
                }
            }
        }

        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (loading) CircularProgressIndicator()

        Button(
            enabled = !loading && Patterns.EMAIL_ADDRESS.matcher(email).matches() &&
                (product == PurchaseProduct.DOMAIN || selectedPlan != null),
            onClick = {
                if (order == null) {
                    loading = true; error = null
                    scope.launch {
                        runCatching {
                            orderService.create(
                                product = product.name.lowercase(),
                                email = email,
                                note = note,
                                sku = selectedPlan?.sku.takeIf { product == PurchaseProduct.SERVER }
                            )
                        }.onSuccess { order = it }.onFailure { error = it.message }
                        loading = false
                    }
                    return@Button
                }
                val current = order ?: return@Button
                if (current.status != "paid") {
                    error = localText("ابتدا پرداخت را انجام دهید و آن را بررسی کنید.", "Pay first, then check the payment.", "Сначала оплатите и проверьте платёж.", "请先付款并检查付款状态。")
                    return@Button
                }
                val body = """
                    Order ID: ${current.id}
                    Product: $productName
                    USD price: $${"%.2f".format(current.usdPrice)}
                    GRAM (Toncoin) amount: ${current.amountTon}
                    Payment tag: ${current.memo}
                    Customer email: $email
                    Notes: ${note.ifBlank { "-" }}
                """.trimIndent()
                val intent = Intent(Intent.ACTION_SENDTO, Uri.parse(
                    "mailto:${Constants.SUPPORT_EMAIL}?subject=${Uri.encode("MoonGate order: $productName")}&body=${Uri.encode(body)}"
                ))
                try {
                    context.startActivity(Intent.createChooser(intent, null))
                    onOrderSubmitted()
                } catch (_: ActivityNotFoundException) {
                    Toast.makeText(context, localText("برنامه ایمیل پیدا نشد.", "No email app was found.", "Почтовое приложение не найдено.", "未找到邮件应用。"), Toast.LENGTH_LONG).show()
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (order == null) {
                if (product == PurchaseProduct.SERVER) {
                    localText("تأیید سرور و محاسبه GRAM (Toncoin)", "Confirm plan and calculate GRAM (Toncoin)", "Подтвердить и рассчитать GRAM (Toncoin)", "确认并计算 GRAM（Toncoin）")
                } else {
                    localText("محاسبه مبلغ GRAM (Toncoin)", "Calculate GRAM (Toncoin) amount", "Рассчитать GRAM (Toncoin)", "计算 GRAM（Toncoin）金额")
                }
            } else {
                localText("ارسال درخواست خرید", "Send purchase request", "Отправить заявку", "发送购买请求")
            })
        }
    }
}

private fun formatMemory(value: Double): String =
    if (value % 1.0 == 0.0) value.toInt().toString() else value.toString()

private fun compactLocations(locations: List<String>): String {
    val shown = locations.take(2)
    val remaining = locations.size - shown.size
    return buildString {
        append(shown.joinToString())
        if (remaining > 0) append(" +").append(remaining)
    }
}

private fun copyToClipboard(context: Context, label: String, value: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
}
