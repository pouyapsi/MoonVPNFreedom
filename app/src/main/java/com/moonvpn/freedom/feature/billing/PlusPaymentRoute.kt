package com.moonvpn.freedom.feature.billing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import android.widget.Toast
import com.moonvpn.freedom.billing.TonWalletLauncher
import com.moonvpn.freedom.data.license.LicenseServiceFactory
import com.moonvpn.freedom.localization.localText

@Composable
fun PlusPaymentRoute(
    onActivated: () -> Unit
) {
    val context = LocalContext.current
    val factory = PlusPaymentViewModelFactory(
        LicenseServiceFactory.service
    )

    val viewModel: PlusPaymentViewModel = viewModel(
        factory = factory
    )

    val state by viewModel.uiState.collectAsState()

    LaunchedEffect(state.verified) {
        if (state.verified) {
            onActivated()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text("Moon VPN Freedom Plus")

        Text(
            text = localText(
                "مبلغ: ${state.amountTon} TON",
                "Amount: ${state.amountTon} TON",
                "Сумма: ${state.amountTon} TON",
                "金额：${state.amountTon} TON"
            ),
            modifier = Modifier.padding(top = 12.dp)
        )

        Button(
            onClick = {
                val opened = runCatching {
                    TonWalletLauncher.launch(
                        context = context,
                        walletAddress = state.walletAddress,
                        amountTon = state.amountTon,
                        memo = state.memoTag
                    )
                }.getOrDefault(false)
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
            enabled = state.walletAddress.isNotBlank() && state.memoTag.isNotBlank(),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 20.dp)
        ) {
            Text(
                localText(
                    "پرداخت با کیف پول TON",
                    "Pay with TON wallet",
                    "Оплатить через TON-кошелёк",
                    "使用 TON 钱包支付"
                )
            )
        }

        Text(
            text = localText(
                "کیف پول: ${state.walletAddress}",
                "Wallet: ${state.walletAddress}",
                "Кошелёк: ${state.walletAddress}",
                "钱包：${state.walletAddress}"
            ),
            modifier = Modifier.padding(top = 12.dp)
        )

        Text(
            text = localText(
                "تگ پرداخت: ${state.memoTag}",
                "Payment tag: ${state.memoTag}",
                "Комментарий платежа: ${state.memoTag}",
                "付款备注：${state.memoTag}"
            ),
            modifier = Modifier.padding(top = 12.dp)
        )

        OutlinedTextField(
            value = state.transactionHash,
            onValueChange = viewModel::setTransactionHash,
            label = {
                Text(
                    localText(
                        "هش تراکنش",
                        "Transaction hash",
                        "Хеш транзакции",
                        "交易哈希"
                    )
                )
            },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 20.dp)
        )

        Button(
            onClick = viewModel::verifyPayment,
            enabled = !state.isVerifying &&
                    state.transactionHash.isNotBlank(),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 20.dp)
        ) {
            if (state.isVerifying) {
                CircularProgressIndicator()
            } else {
                Text(
                    localText(
                        "بررسی پرداخت",
                        "Verify payment",
                        "Проверить платёж",
                        "验证付款"
                    )
                )
            }
        }

        state.errorMessage?.let {
            Text(
                text = it,
                modifier = Modifier.padding(top = 16.dp)
            )
        }
    }
}
