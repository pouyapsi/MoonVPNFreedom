package com.moonvpn.freedom.feature.billing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.moonvpn.freedom.data.license.LicenseServiceFactory

@Composable
fun PlusPaymentRoute(
    onActivated: () -> Unit
) {
    val factory = PlusPaymentViewModelFactory(
        LicenseServiceFactory.service
    )

    val viewModel: PlusPaymentViewModel = viewModel(
        factory = factory
    )

    val state by viewModel.uiState.collectAsState()

    if (state.verified) {
        onActivated()
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text("Moon VPN Freedom Plus")

        Text(
            text = "Amount: ${state.amountTon} TON",
            modifier = Modifier.padding(top = 12.dp)
        )

        Text(
            text = "Wallet: ${state.walletAddress}",
            modifier = Modifier.padding(top = 12.dp)
        )

        Text(
            text = "Payment tag: ${state.memoTag}",
            modifier = Modifier.padding(top = 12.dp)
        )

        OutlinedTextField(
            value = state.transactionHash,
            onValueChange = viewModel::setTransactionHash,
            label = {
                Text("Transaction Hash")
            },
            singleLine = true,
            modifier = Modifier.padding(top = 20.dp)
        )

        Button(
            onClick = viewModel::verifyPayment,
            enabled = !state.isVerifying &&
                    state.transactionHash.isNotBlank(),
            modifier = Modifier.padding(top = 20.dp)
        ) {
            if (state.isVerifying) {
                CircularProgressIndicator()
            } else {
                Text("Verify Payment")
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