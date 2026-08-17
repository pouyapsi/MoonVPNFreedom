package com.moonvpn.freedom.feature.billing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.moonvpn.freedom.billing.TonPaymentManager

@Composable
fun PlusPaymentScreen(
    onPaymentSubmitted: (memoTag: String, transactionHash: String) -> Unit
) {
    val payment = remember {
        TonPaymentManager.createPaymentRequest()
    }

    var transactionHash by remember {
        mutableStateOf("")
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {

        Text(
            text = "Moon VPN Freedom Plus"
        )

        Text(
            text = "Payment amount: 4 GRAM (Toncoin) / 30 days",
            modifier = Modifier.padding(top = 16.dp)
        )

        Text(
            text = "Send exactly 4 GRAM (Toncoin) for one 30-day Plus period:",
            modifier = Modifier.padding(top = 16.dp)
        )

        Text(
            text = payment.walletAddress,
            modifier = Modifier.padding(top = 8.dp)
        )

        Text(
            text = "Payment tag: ${payment.memoTag}",
            modifier = Modifier.padding(top = 16.dp)
        )

        OutlinedTextField(
            value = transactionHash,
            onValueChange = {
                transactionHash = it
            },
            label = {
                Text("Transaction Hash")
            },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 20.dp)
        )

        Button(
            onClick = {
                onPaymentSubmitted(
                    payment.memoTag,
                    transactionHash.trim()
                )
            },
            enabled = transactionHash.isNotBlank(),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 20.dp)
        ) {
            Text("Verify Payment")
        }
    }
}
